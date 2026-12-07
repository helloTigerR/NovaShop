package com.novashop.catalog.infrastructure.cache;

import com.novashop.catalog.api.dto.ProductDetail;
import com.novashop.catalog.application.port.ProductCache;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** local profile 内存缓存，保持与 Redis 实现相同的读写失效语义。 */
@Component
@Profile("local")
public class InMemoryProductCache implements ProductCache {

    private final Map<String, ProductDetail> store = new ConcurrentHashMap<>();

    @Override
    public Optional<ProductDetail> get(String productId) {
        return Optional.ofNullable(store.get(productId));
    }

    @Override
    public void put(ProductDetail detail) {
        store.put(detail.getProductId(), detail);
    }

    @Override
    public void evict(String productId) {
        store.remove(productId);
    }
}
