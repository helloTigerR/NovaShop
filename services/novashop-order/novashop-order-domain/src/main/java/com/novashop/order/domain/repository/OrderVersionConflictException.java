package com.novashop.order.domain.repository;

/** 订单乐观锁冲突。 */
public class OrderVersionConflictException extends RuntimeException {
    public OrderVersionConflictException() {
        super("订单版本已变化");
    }
}
