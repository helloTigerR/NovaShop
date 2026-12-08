package com.novashop.order.domain.repository;

/** (userId, idempotencyKey) 唯一键竞争，调用方应回读首单。 */
public class OrderAlreadyExistsException extends RuntimeException {
    public OrderAlreadyExistsException() {
        super("订单幂等键已存在");
    }
}
