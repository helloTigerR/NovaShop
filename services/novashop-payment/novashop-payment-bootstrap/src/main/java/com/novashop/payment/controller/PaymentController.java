package com.novashop.payment.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ApiResponse;
import com.novashop.payment.api.dto.PaymentView;
import com.novashop.payment.api.dto.RefundRequest;
import com.novashop.payment.application.command.ChannelCallbackCommand;
import com.novashop.payment.application.command.RefundPaymentCommand;
import com.novashop.payment.application.handler.ChannelCallbackHandler;
import com.novashop.payment.application.handler.GetPaymentHandler;
import com.novashop.payment.application.handler.RefundPaymentHandler;
import com.novashop.payment.application.port.PaymentAuthenticator;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.repository.PaymentRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * 支付 REST 控制器。对应 contracts/openapi/payment.yaml。
 * callback 不需要 JWT（HMAC 验签）；其余端点需要 JWT。
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentAuthenticator authenticator;
    private final GetPaymentHandler getPaymentHandler;
    private final RefundPaymentHandler refundPaymentHandler;
    private final ChannelCallbackHandler callbackHandler;
    private final PaymentRepository paymentRepository;
    private final ObjectMapper objectMapper;
    private final ClockProvider clock;

    @GetMapping("/{paymentId}")
    public ApiResponse<PaymentView> getPayment(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String paymentId) {
        authenticator.authenticate(authorization);
        return ApiResponse.ok(getPaymentHandler.handle(paymentId));
    }

    @PostMapping("/{paymentId}/refund")
    public ApiResponse<PaymentView> refund(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String paymentId,
            @Valid @RequestBody RefundRequest request) {
        authenticator.authenticate(authorization);
        // 骨架：若支付单不存在先创建一笔 SUCCEEDED 的，便于验证退款链路
        paymentRepository.findById(paymentId).orElseGet(() -> {
            Payment p = Payment.create(paymentId, "mock-order", "mock-user",
                    request.getAmount(), "CNY", "MOCK", clock.now(), clock.now().plusSeconds(1800));
            p.markSucceeded("mock-txn-" + paymentId, clock.now());
            return paymentRepository.save(p);
        });
        return ApiResponse.ok(refundPaymentHandler.handle(RefundPaymentCommand.builder()
                .paymentId(paymentId).amount(request.getAmount()).reason(request.getReason()).build()));
    }

    @PostMapping("/callback/{channel}")
    public Map<String, String> callback(
            @PathVariable String channel,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Nonce", required = false) String nonce,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody String rawBody) {
        ChannelCallbackCommand command = parseCallback(channel, rawBody, timestamp, nonce, signature);
        callbackHandler.handle(command);
        return Map.of("code", "OK", "message", "success");
    }

    private ChannelCallbackCommand parseCallback(String channel, String rawBody,
                                                 String timestamp, String nonce, String signature) {
        String channelTxnId = null;
        String paymentId = null;
        long amount = 0L;
        String currency = "CNY";
        String status = null;
        Instant paidAt = null;
        if (rawBody != null && !rawBody.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(rawBody);
                channelTxnId = text(node, "channelTxnId");
                paymentId = text(node, "paymentId");
                amount = node.path("amount").asLong(0L);
                currency = text(node, "currency");
                status = text(node, "status");
                String paidAtText = text(node, "paidAt");
                if (paidAtText != null) {
                    paidAt = Instant.parse(paidAtText);
                }
            } catch (Exception ignored) {
                // 报文解析失败时按已有字段继续，由验签/状态机兜底拒绝
            }
        }
        return ChannelCallbackCommand.builder()
                .channel(channel)
                .channelTxnId(channelTxnId)
                .paymentId(paymentId)
                .amount(amount)
                .currency(currency)
                .status(status)
                .paidAt(paidAt)
                .rawBody(rawBody)
                .timestamp(timestamp)
                .nonce(nonce)
                .signature(signature)
                .build();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }
}
