package com.novashop.search.domain.repository;

import com.novashop.search.domain.model.ProductDocument;

import java.util.List;

/** 检索仓储接口（领域层定义，基础设施层实现；完整实现基于 OpenSearch）。 */
public interface SearchRepository {

    List<ProductDocument> search(String keyword, int page, int size);

    void save(ProductDocument doc);
}
