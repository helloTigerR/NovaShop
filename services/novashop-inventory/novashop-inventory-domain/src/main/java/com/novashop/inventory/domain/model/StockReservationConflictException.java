package com.novashop.inventory.domain.model;

import lombok.Getter;

/** 同一订单以不同请求内容重复预占。 */
@Getter
public class StockReservationConflictException extends RuntimeException {

    private final String orderId;

    public StockReservationConflictException(String orderId) {
        super("订单 " + orderId + " 已存在不同请求内容的库存预占");
        this.orderId = orderId;
    }
}
