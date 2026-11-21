package com.novashop.payment.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.payment.api.dto.PaymentView;
import com.novashop.payment.application.command.RefundPaymentCommand;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.domain.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 退款命令处理器。
 * 完整流程：校验支付单状态 → 调渠道退款 API → 落库 → 发 payment.refunded 事件。
 * 骨架直接流转状态为 REFUNDED。
 */
@Component
@RequiredArgsConstructor
public class RefundPaymentHandler {

    private final PaymentRepository paymentRepository;

    public PaymentView handle(RefundPaymentCommand cmd) {
        Payment payment = paymentRepository.findById(cmd.getPaymentId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_NOT_FOUND, "支付单不存在"));
        payment.transition(PaymentStatus.REFUNDED);
        paymentRepository.save(payment);
        return toView(payment);
    }

    public static PaymentView toView(Payment p) {
        return PaymentView.builder()
                .paymentId(p.getPaymentId())
                .orderId(p.getOrderId())
                .amount(p.getAmount())
                .currency(p.getCurrency())
                .channel(p.getChannel())
                .status(p.getStatus())
                .createdAt(p.getCreatedAt())
                .build();
    }
}
