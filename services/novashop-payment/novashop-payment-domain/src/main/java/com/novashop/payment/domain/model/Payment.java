package com.novashop.payment.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.Getter;

import java.time.Instant;

/**
 * 支付单聚合根。
 * 状态机单入口 {@link #transition(PaymentStatus)}，非法流转抛 BusinessException。
 */
@Getter
public class Payment {

    private final String paymentId;
    private final String orderId;
    private final long amount;
    private final String currency;
    private String channel;
    private PaymentStatus status;
    private final Instant createdAt;

    public Payment(String paymentId, String orderId, long amount, String currency, Instant createdAt) {
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.amount = amount;
        this.currency = currency;
        this.status = PaymentStatus.PENDING;
        this.createdAt = createdAt;
    }

    public void transition(PaymentStatus target) {
        if (!canTransition(this.status, target)) {
            throw new BusinessException(ErrorCode.PAYMENT_INVALID_STATE,
                    String.format("支付单状态 %s 不允许流转到 %s", this.status, target));
        }
        this.status = target;
    }

    private boolean canTransition(PaymentStatus from, PaymentStatus to) {
        return switch (from) {
            case PENDING -> to == PaymentStatus.SUCCEEDED || to == PaymentStatus.FAILED || to == PaymentStatus.CLOSED;
            case SUCCEEDED -> to == PaymentStatus.REFUNDED;
            default -> false;
        };
    }

    public void bindChannel(String channel) {
        this.channel = channel;
    }
}
