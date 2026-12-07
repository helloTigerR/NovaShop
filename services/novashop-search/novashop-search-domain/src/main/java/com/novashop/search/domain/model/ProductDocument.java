package com.novashop.search.domain.model;

import lombok.Value;

import java.time.Instant;

/**
 * 商品检索文档（search 上下文自有模型，由 product.changed 事件构建）。
 * 防腐：不依赖 catalog 表结构，仅依赖事件契约（docs/05 §1.1）。
 * version 来自 catalog 聚合，用于外部版本号幂等写入与乱序丢弃。
 */
@Value
public class ProductDocument {
    String productId;
    String title;
    String categoryId;
    String categoryName;
    long priceAmount;
    String coverUrl;
    int salesCount;
    String status;
    long version;
    Instant indexedAt;
}
