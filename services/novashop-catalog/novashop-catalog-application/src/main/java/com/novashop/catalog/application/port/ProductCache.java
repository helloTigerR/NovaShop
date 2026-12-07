package com.novashop.catalog.application.port;

import com.novashop.catalog.api.dto.ProductDetail;

import java.util.Optional;

/** 商品详情缓存端口。docker/prod 用 Redis（TTL 300s + 抖动），local 用内存。 */
public interface ProductCache {

    Optional<ProductDetail> get(String productId);

    void put(ProductDetail detail);

    /** 写后失效，保证详情与主库一致。 */
    void evict(String productId);
}
