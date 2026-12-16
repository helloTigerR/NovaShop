package com.novashop.order.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** orders 表映射。 */
@Getter
@Setter
@Entity
@Table(name = "orders")
public class OrderJpaEntity {

    @Id
    @Column(name = "order_id", length = 32)
    private String orderId;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "payable_amount", nullable = false)
    private long payableAmount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "address_id", nullable = false, length = 64)
    private String addressId;

    @Column(name = "remark", length = 256)
    private String remark;

    @Column(name = "reservation_id", length = 64)
    private String reservationId;

    @Column(name = "close_reason", length = 32)
    private String closeReason;

    @Column(name = "payment_id", length = 32)
    private String paymentId;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expire_at", nullable = false)
    private Instant expireAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;
}
