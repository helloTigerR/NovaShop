package com.novashop.inventory.domain.model;

/** 库存预占记录状态。与 contracts/openapi/_common.yaml StockReservationStatus 对齐。 */
public enum StockReservationStatus {
    RESERVED,
    RELEASED,
    DEDUCTED,
    EXPIRED
}
