package com.novashop.order.domain.model;

import com.novashop.common.web.exception.BusinessException;
import com.novashop.common.web.ErrorCode;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

/**
 * 订单聚合根。
 * <p>
 * DDD 规则：状态变更必须通过领域方法（如 {@link #transition(OrderStatus)}），
 * 禁止外部直接 setStatus。价格快照在创建时固化，后续不可变。
 */
@Getter
public class Order {

    private final String orderId;
    private final String userId;
    private final List<OrderItem> items;
    private OrderStatus status;
    private final long totalAmount;      // 分
    private final long payableAmount;    // 分
    private final String currency;
    private final Instant expireAt;

    public Order(String orderId, String userId, List<OrderItem> items, long payableAmount,
                 String currency, Instant expireAt) {
        this.orderId = orderId;
        this.userId = userId;
        this.items = List.copyOf(items);
        this.status = OrderStatus.CREATED;
        this.totalAmount = items.stream().mapToLong(OrderItem::subtotalAmount).sum();
        this.payableAmount = payableAmount;
        this.currency = currency;
        this.expireAt = expireAt;
    }

    /**
     * 状态机流转单入口。非法流转抛出 {@link BusinessException} ORD-5001。
     * 合法流转见 docs/05 §2.4。
     */
    public void transition(OrderStatus target) {
        if (!canTransition(this.status, target)) {
            throw new BusinessException(ErrorCode.ORDER_INVALID_STATE,
                    String.format("订单状态 %s 不允许流转到 %s", this.status, target));
        }
        this.status = target;
    }

    private boolean canTransition(OrderStatus from, OrderStatus to) {
        return switch (from) {
            case CREATED -> to == OrderStatus.STOCK_RESERVED || to == OrderStatus.CLOSED;
            case STOCK_RESERVED -> to == OrderStatus.PAYING || to == OrderStatus.CLOSED;
            case PAYING -> to == OrderStatus.PAID || to == OrderStatus.CLOSED;
            case PAID -> to == OrderStatus.FULFILLING || to == OrderStatus.REFUNDING;
            case FULFILLING -> to == OrderStatus.COMPLETED;
            case REFUNDING -> to == OrderStatus.CLOSED;
            case COMPLETED, CLOSED -> false; // 终态
        };
    }
}
