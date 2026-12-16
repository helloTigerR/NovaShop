package com.novashop.inventory.domain.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

/** 库存预占聚合，包含规范化后的全部 SKU 明细。 */
@Getter
public class StockReservation {

    private final String reservationId;
    private final String orderId;
    private final List<Item> items;
    private final String requestHash;
    private final StockReservationStatus status;
    private final Instant createdAt;
    private final Instant expireAt;

    public StockReservation(String reservationId, String orderId, List<Item> items, String requestHash,
                            Instant createdAt, Instant expireAt) {
        this(reservationId, orderId, items, requestHash, StockReservationStatus.RESERVED, createdAt, expireAt);
    }

    private StockReservation(String reservationId, String orderId, List<Item> items, String requestHash,
                             StockReservationStatus status, Instant createdAt, Instant expireAt) {
        this.reservationId = reservationId;
        this.orderId = orderId;
        this.items = List.copyOf(items);
        this.requestHash = requestHash;
        this.status = status;
        this.createdAt = createdAt;
        this.expireAt = expireAt;
    }

    public static StockReservation reconstitute(String reservationId, String orderId, List<Item> items,
                                                String requestHash, StockReservationStatus status,
                                                Instant createdAt, Instant expireAt) {
        return new StockReservation(reservationId, orderId, items, requestHash, status, createdAt, expireAt);
    }

    /** 返回 status=DEDUCTED 的不可变副本，其余字段保持不变；用于扣减语义与测试。 */
    public StockReservation deducted() {
        return new StockReservation(reservationId, orderId, items, requestHash,
                StockReservationStatus.DEDUCTED, createdAt, expireAt);
    }

    public boolean hasSameRequest(String otherRequestHash) {
        return requestHash.equals(otherRequestHash);
    }

    @Getter
    @AllArgsConstructor
    public static class Item {
        private String skuId;
        private int quantity;
    }
}
