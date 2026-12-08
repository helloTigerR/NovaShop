package com.novashop.catalog.domain.repository;

import com.novashop.catalog.domain.model.Product;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** 商品仓储接口（领域层定义，基础设施层实现）。 */
public interface ProductRepository {

    Product save(Product product);

    Optional<Product> findById(String productId);

    /** 按 SKU 集合批量查询所属商品聚合，不存在的 SKU 不补占位数据。 */
    List<Product> findBySkuIds(Collection<String> skuIds);

    /** 分页查询。keyword 为标题包含匹配（复杂检索走 search 服务）。 */
    List<Product> search(String categoryId, String status, String keyword, int page, int size);

    long count(String categoryId, String status, String keyword);
}
