package com.novashop.payment.application.handler;

import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.payment.application.command.ChannelCallbackCommand;
import com.novashop.payment.application.port.PaymentCallbackNonceStore;
import com.novashop.payment.application.port.PaymentTransactionPort;
import com.novashop.payment.application.service.HmacSignatureVerifier;
import com.novashop.payment.application.service.PaymentEventFactory;
import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.domain.repository.PaymentChannelTxnConflictException;
import com.novashop.payment.domain.repository.PaymentNotFoundException;
import com.novashop.payment.domain.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/**
 * 渠道回调处理。严格顺序：
 * ① 时间戳窗口 ±5min → 400；
 * ② 按 channelTxnId 查单，已 SUCCEEDED → 直接返回成功（幂等，不验签不写 Outbox）；
 * ③ nonce 去重，重复 → 400；
 * ④ HMAC 验签失败 → PAY-6003；
 * ⑤ 加载支付单 → markSucceeded → 同事务保存支付单 + 写 payment.succeeded Outbox。
 */
@Component
@RequiredArgsConstructor
public class ChannelCallbackHandler {

    private static final long WINDOW_SECONDS = 300L;

    private final PaymentRepository paymentRepository;
    private final PaymentTransactionPort transactionPort;
    private final PaymentEventFactory eventFactory;
    private final PaymentCallbackNonceStore nonceStore;
    private final HmacSignatureVerifier signatureVerifier;
    private final ClockProvider clock;

    public void handle(ChannelCallbackCommand cmd) {
        // ① 时间戳窗口校验
        validateTimestamp(cmd.getTimestamp());

        // ② 按 channelTxnId 幂等：已成功直接 ACK
        Optional<Payment> byTxn = paymentRepository.findByChannelTxnId(cmd.getChannelTxnId());
        if (byTxn.isPresent() && byTxn.get().getStatus() == PaymentStatus.SUCCEEDED) {
            return;
        }

        // ③ nonce 去重
        if (!nonceStore.tryRegister(cmd.getChannel(), cmd.getNonce())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "回调 nonce 重复");
        }

        // ④ HMAC 验签
        if (!signatureVerifier.verify(cmd.getTimestamp(), cmd.getNonce(), cmd.getRawBody(), cmd.getSignature())) {
            throw new BusinessException(ErrorCode.SIGNATURE_INVALID, "签名校验失败");
        }

        // 仅处理成功回调；失败状态 ACK 但不改动支付单（失败流程不在本切片范围）
        if (!"SUCCESS".equalsIgnoreCase(cmd.getStatus())) {
            return;
        }

        // ⑤ 加载支付单 → markSucceeded → 同事务写支付单 + Outbox
        Payment payment = loadPayment(cmd);
        payment.markSucceeded(cmd.getChannelTxnId(), cmd.getPaidAt() != null ? cmd.getPaidAt() : clock.now());
        OutboxItem event = eventFactory.paymentSucceeded(payment, payment.getSucceededAt());
        try {
            transactionPort.markSucceeded(payment, event);
        } catch (PaymentChannelTxnConflictException race) {
            // 并发回调：胜者已提交，回读确认成功即幂等 ACK
            paymentRepository.findByChannelTxnId(cmd.getChannelTxnId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.BAD_REQUEST, "回调处理冲突"));
        }
    }

    private Payment loadPayment(ChannelCallbackCommand cmd) {
        if (cmd.getPaymentId() != null && !cmd.getPaymentId().isBlank()) {
            return paymentRepository.findById(cmd.getPaymentId())
                    .orElseThrow(PaymentNotFoundException::new);
        }
        return paymentRepository.findByChannelTxnId(cmd.getChannelTxnId())
                .orElseThrow(PaymentNotFoundException::new);
    }

    private void validateTimestamp(String timestamp) {
        if (timestamp == null || timestamp.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "缺少 X-Timestamp");
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "X-Timestamp 格式非法");
        }
        long now = clock.now().getEpochSecond();
        if (Math.abs(now - ts) > WINDOW_SECONDS) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "回调时间戳超出允许窗口");
        }
    }
}
