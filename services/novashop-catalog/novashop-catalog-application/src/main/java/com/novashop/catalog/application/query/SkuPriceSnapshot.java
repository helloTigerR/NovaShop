package com.novashop.catalog.application.query;

import com.novashop.catalog.domain.model.ProductStatus;

/** checkout 取价查询模型，不依赖具体传输协议。 */
public record SkuPriceSnapshot(
        String skuId,
        String productId,
        String skuName,
        long priceAmount,
        String currency,
        ProductStatus status,
        long version) {
}
