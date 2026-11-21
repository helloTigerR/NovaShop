package com.novashop.inventory.domain.model;

import lombok.Getter;

import java.time.Instant;

/** 库存预占记录值对象。 */
@Getter
public class StockReservation {

    private final String reservationId;
    private final String orderId;
    private final String skuId;
    private final int quantity;
    private StockReservationStatus status;
    private final Instant createdAt;

    public StockReservation(String reservationId, String orderId, String skuId, int quantity, Instant createdAt) {
        this.reservationId = reservationId;
        this.orderId = orderId;
        this.skuId = skuId;
        this.quantity = quantity;
        this.status = StockReservationStatus.RESERVED;
        this.createdAt = createdAt;
    }

    public void release() {
        this.status = StockReservationStatus.RELEASED;
    }

    public void deduct() {
        this.status = StockReservationStatus.DEDUCTED;
    }
}
