package com.novashop.catalog.infrastructure.repository;

import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.repository.ProductRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 商品仓储内存实现（骨架阶段）。 */
@Repository
public class InMemoryProductRepository implements ProductRepository {

    private final Map<String, Product> store = new ConcurrentHashMap<>();

    @Override
    public Product save(Product product) {
        store.put(product.getProductId(), product);
        return product;
    }

    @Override
    public Optional<Product> findById(String productId) {
        return Optional.ofNullable(store.get(productId));
    }
}
