package com.novashop.search.domain.model;

import lombok.Value;

import java.time.Instant;

/**
 * 商品检索文档（search 上下文自有模型，由 product.changed 事件构建）。
 * 防腐：不依赖 catalog 表结构，仅依赖事件契约（docs/05 §1.1）。
 */
@Value
public class ProductDocument {
    String productId;
    String title;
    long minPriceAmount;
    String status;
    Instant indexedAt;
}
