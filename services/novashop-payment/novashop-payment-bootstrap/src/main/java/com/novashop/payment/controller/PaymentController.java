package com.novashop.payment.controller;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ApiResponse;
import com.novashop.payment.api.dto.PaymentView;
import com.novashop.payment.api.dto.RefundRequest;
import com.novashop.payment.application.command.RefundPaymentCommand;
import com.novashop.payment.application.handler.RefundPaymentHandler;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.repository.PaymentRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 支付 REST 控制器。对应 contracts/openapi/payment.yaml。
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final RefundPaymentHandler refundPaymentHandler;
    private final PaymentRepository paymentRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    @GetMapping("/{paymentId}")
    public ApiResponse<PaymentView> getPayment(@PathVariable String paymentId) {
        return ApiResponse.ok(paymentRepository.findById(paymentId)
                .map(RefundPaymentHandler::toView)
                .orElseGet(() -> PaymentView.builder()
                        .paymentId(paymentId).orderId("mock-order").amount(0)
                        .currency("CNY").status(com.novashop.payment.domain.model.PaymentStatus.PENDING)
                        .createdAt(clock.now()).build()));
    }

    @PostMapping("/{paymentId}/refund")
    public ApiResponse<PaymentView> refund(@PathVariable String paymentId,
                                           @Valid @RequestBody RefundRequest request) {
        // 骨架：若支付单不存在先创建一笔 SUCCEEDED 的，便于验证退款链路
        paymentRepository.findById(paymentId).orElseGet(() -> {
            Payment p = new Payment(paymentId, "mock-order", request.getAmount(), "CNY", clock.now());
            p.bindChannel("mock");
            p.transition(com.novashop.payment.domain.model.PaymentStatus.SUCCEEDED);
            return paymentRepository.save(p);
        });
        return ApiResponse.ok(refundPaymentHandler.handle(RefundPaymentCommand.builder()
                .paymentId(paymentId).amount(request.getAmount()).reason(request.getReason()).build()));
    }

    @PostMapping("/callback/{channel}")
    public ApiResponse<String> callback(@PathVariable String channel) {
        return ApiResponse.ok("callback received:" + channel);
    }
}
