package com.novashop.order.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

/** 订单聚合根。价格和 SKU 名称在创建时固化，状态只能经状态机流转。 */
@Getter
public class Order {

    private final String orderId;
    private final String userId;
    private final List<OrderItem> items;
    private final String idempotencyKey;
    private final String requestHash;
    private final String addressId;
    private final String remark;
    private final long totalAmount;
    private final long payableAmount;
    private final String currency;
    private final Instant createdAt;
    private final Instant expireAt;
    private final long version;

    private OrderStatus status;
    private String reservationId;
    private String closeReason;
    private String paymentId;
    private Instant paidAt;

    public Order(String orderId, String userId, List<OrderItem> items,
                 String idempotencyKey, String requestHash, String addressId, String remark,
                 String currency, Instant createdAt, Instant expireAt) {
        this(orderId, userId, items, idempotencyKey, requestHash, addressId, remark,
                sum(items), sum(items), currency, createdAt, expireAt,
                OrderStatus.CREATED, null, null, null, null, 0L);
    }

    private Order(String orderId, String userId, List<OrderItem> items,
                  String idempotencyKey, String requestHash, String addressId, String remark,
                  long totalAmount, long payableAmount, String currency,
                  Instant createdAt, Instant expireAt, OrderStatus status,
                  String reservationId, String closeReason, String paymentId, Instant paidAt,
                  long version) {
        this.orderId = orderId;
        this.userId = userId;
        this.items = List.copyOf(items);
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.addressId = addressId;
        this.remark = remark;
        this.totalAmount = totalAmount;
        this.payableAmount = payableAmount;
        this.currency = currency;
        this.createdAt = createdAt;
        this.expireAt = expireAt;
        this.status = status;
        this.reservationId = reservationId;
        this.closeReason = closeReason;
        this.paymentId = paymentId;
        this.paidAt = paidAt;
        this.version = version;
    }

    /** 从持久化快照还原，不经过创建逻辑，也不改变已持久化状态。 */
    public static Order reconstitute(String orderId, String userId, List<OrderItem> items,
                                     String idempotencyKey, String requestHash,
                                     String addressId, String remark, long totalAmount,
                                     long payableAmount, String currency, Instant createdAt,
                                     Instant expireAt, OrderStatus status, String reservationId,
                                     String closeReason, String paymentId, Instant paidAt,
                                     long version) {
        return new Order(orderId, userId, items, idempotencyKey, requestHash, addressId, remark,
                totalAmount, payableAmount, currency, createdAt, expireAt, status,
                reservationId, closeReason, paymentId, paidAt, version);
    }

    public void markStockReserved(String reservationId) {
        if (reservationId == null || reservationId.isBlank()) {
            throw new IllegalArgumentException("reservationId 不能为空");
        }
        transition(OrderStatus.STOCK_RESERVED);
        this.reservationId = reservationId;
    }

    public void close(String reason) {
        transition(OrderStatus.CLOSED);
        this.closeReason = reason;
    }

    /** STOCK_RESERVED → PAYING，仅在状态合法时写入 paymentId；非法流转抛 ORD-5001。 */
    public void initiatePayment(String paymentId, Instant now) {
        if (paymentId == null || paymentId.isBlank()) {
            throw new IllegalArgumentException("paymentId 不能为空");
        }
        transition(OrderStatus.PAYING);
        this.paymentId = paymentId;
    }

    /** PAYING → PAID 并写入 paidAt；已 PAID 时幂等无操作；非法流转抛 ORD-5001。 */
    public void markPaid(Instant paidAt) {
        if (this.status == OrderStatus.PAID) {
            return;
        }
        transition(OrderStatus.PAID);
        this.paidAt = paidAt;
    }

    /** 状态机流转单入口。非法流转抛出 ORD-5001。 */
    public void transition(OrderStatus target) {
        if (!canTransition(this.status, target)) {
            throw new BusinessException(ErrorCode.ORDER_INVALID_STATE,
                    String.format("订单状态 %s 不允许流转到 %s", this.status, target));
        }
        this.status = target;
    }

    private static long sum(List<OrderItem> items) {
        long total = 0L;
        for (OrderItem item : items) {
            total = Math.addExact(total, item.subtotalAmount());
        }
        return total;
    }

    private boolean canTransition(OrderStatus from, OrderStatus to) {
        return switch (from) {
            case CREATED -> to == OrderStatus.STOCK_RESERVED || to == OrderStatus.CLOSED;
            case STOCK_RESERVED -> to == OrderStatus.PAYING || to == OrderStatus.CLOSED;
            case PAYING -> to == OrderStatus.PAID || to == OrderStatus.CLOSED;
            case PAID -> to == OrderStatus.FULFILLING || to == OrderStatus.REFUNDING;
            case FULFILLING -> to == OrderStatus.COMPLETED;
            case REFUNDING -> to == OrderStatus.CLOSED;
            case COMPLETED, CLOSED -> false;
        };
    }
}
