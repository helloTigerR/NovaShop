package com.novashop.payment.domain.model;

/** 支付单状态。与 contracts/openapi/_common.yaml PaymentStatus 对齐。只允许 PENDING→SUCCEEDED/FAILED/CLOSED。 */
public enum PaymentStatus {
    PENDING,
    SUCCEEDED,
    FAILED,
    CLOSED,
    REFUNDED
}
