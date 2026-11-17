package com.novashop.order.domain.repository;

import com.novashop.order.domain.model.Order;

import java.util.Optional;

/**
 * 订单仓储接口（领域层定义，基础设施层实现）。
 */
public interface OrderRepository {

    Order save(Order order);

    Optional<Order> findById(String orderId);

    /** 幂等键去重：同一 (userId, idempotencyKey) 只允许一单。 */
    Optional<Order> findByIdempotencyKey(String userId, String idempotencyKey);
}
