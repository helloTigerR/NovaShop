package com.novashop.catalog.domain.model;

/** 商品上下架状态。与 contracts/openapi/_common.yaml ProductStatus 对齐。 */
public enum ProductStatus {
    DRAFT,
    ON_SALE,
    OFF_SALE,
    DELETED
}
