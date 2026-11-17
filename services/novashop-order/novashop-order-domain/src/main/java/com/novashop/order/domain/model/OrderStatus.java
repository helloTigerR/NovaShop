package com.novashop.order.domain.model;

/**
 * 订单状态枚举。与 contracts/openapi/_common.yaml OrderStatus 对齐。
 * 状态机流转必须经 {@link Order#transition(OrderStatus)} 单入口，禁止直接 setStatus。
 * 状态图见 docs/05 §2.4。
 */
public enum OrderStatus {
    CREATED,
    STOCK_RESERVED,
    PAYING,
    PAID,
    FULFILLING,
    COMPLETED,
    REFUNDING,
    CLOSED
}
