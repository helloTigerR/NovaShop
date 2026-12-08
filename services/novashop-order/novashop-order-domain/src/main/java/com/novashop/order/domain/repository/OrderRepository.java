package com.novashop.order.domain.repository;

import com.novashop.order.domain.model.Order;

import java.util.Optional;

/** 订单仓储接口。 */
public interface OrderRepository {

    Order save(Order order);

    Optional<Order> findById(String orderId);

    Optional<Order> findByIdempotencyKey(String userId, String idempotencyKey);
}
