package com.novashop.payment.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.payment.domain.repository.PaymentInvalidStateException;
import lombok.Getter;

import java.time.Instant;

/**
 * 支付单聚合根。
 * 新建走 {@link #create}（PENDING），持久化重建走 {@link #reconstitute}。
 * 状态机单入口 {@link #transition(PaymentStatus)}；渠道成功回调走 {@link #markSucceeded}。
 */
@Getter
public class Payment {

    private final String paymentId;
    private final String orderId;
    private final String userId;
    /** 幂等键，约定等于 orderId。 */
    private final String idempotencyKey;
    private final long amount;
    private final String currency;
    private String channel;
    private String channelTxnId;
    private PaymentStatus status;
    private final Instant createdAt;
    private final Instant expireAt;
    private Instant succeededAt;
    private long version;

    private Payment(String paymentId, String orderId, String userId, String idempotencyKey,
                    long amount, String currency, String channel, String channelTxnId,
                    PaymentStatus status, Instant createdAt, Instant expireAt,
                    Instant succeededAt, long version) {
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.amount = amount;
        this.currency = currency;
        this.channel = channel;
        this.channelTxnId = channelTxnId;
        this.status = status;
        this.createdAt = createdAt;
        this.expireAt = expireAt;
        this.succeededAt = succeededAt;
        this.version = version;
    }

    /** 工厂：创建一笔 PENDING 支付单，幂等键取 orderId。 */
    public static Payment create(String paymentId, String orderId, String userId, long amount,
                                 String currency, String channel, Instant createdAt, Instant expireAt) {
        return new Payment(paymentId, orderId, userId, orderId, amount, currency,
                channel, null, PaymentStatus.PENDING, createdAt, expireAt, null, 0L);
    }

    /** 从持久化快照重建聚合。 */
    public static Payment reconstitute(String paymentId, String orderId, String userId,
                                       String idempotencyKey, long amount, String currency,
                                       String channel, String channelTxnId, PaymentStatus status,
                                       Instant createdAt, Instant expireAt, Instant succeededAt,
                                       long version) {
        return new Payment(paymentId, orderId, userId, idempotencyKey, amount, currency,
                channel, channelTxnId, status, createdAt, expireAt, succeededAt, version);
    }

    /**
     * 渠道回调成功：仅允许 PENDING → SUCCEEDED；幂等——已是 SUCCEEDED 且同 channelTxnId 时无操作。
     */
    public void markSucceeded(String channelTxnId, Instant paidAt) {
        if (this.status == PaymentStatus.SUCCEEDED) {
            if (channelTxnId != null && channelTxnId.equals(this.channelTxnId)) {
                return;
            }
            throw new PaymentInvalidStateException(
                    String.format("支付单 %s 已成功，不允许重复记账", this.paymentId));
        }
        if (this.status != PaymentStatus.PENDING) {
            throw new PaymentInvalidStateException(
                    String.format("支付单状态 %s 不允许标记成功", this.status));
        }
        this.channelTxnId = channelTxnId;
        this.succeededAt = paidAt;
        this.status = PaymentStatus.SUCCEEDED;
    }

    /** 通用状态流转（退款骨架仍使用：SUCCEEDED → REFUNDED）。非法流转抛 BusinessException。 */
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
