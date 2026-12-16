package com.novashop.payment.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** payments 表映射。 */
@Getter
@Setter
@Entity
@Table(name = "payments")
public class PaymentJpaEntity {

    @Id
    @Column(name = "payment_id", length = 32)
    private String paymentId;

    @Column(name = "order_id", nullable = false, length = 32)
    private String orderId;

    @Column(name = "user_id", length = 64)
    private String userId;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    @Column(name = "amount")
    private long amount;

    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "channel", length = 16)
    private String channel;

    @Column(name = "channel_txn_id", length = 64)
    private String channelTxnId;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "expire_at")
    private Instant expireAt;

    @Column(name = "succeeded_at")
    private Instant succeededAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;
}
