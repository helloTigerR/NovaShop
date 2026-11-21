package com.novashop.catalog.domain.repository;

import com.novashop.catalog.domain.model.Product;

import java.util.Optional;

/** 商品仓储接口（领域层定义，基础设施层实现）。 */
public interface ProductRepository {

    Product save(Product product);

    Optional<Product> findById(String productId);
}
