package com.novashop.search.domain.repository;

import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.model.SearchCriteria;
import com.novashop.search.domain.model.SearchResult;

/** 检索仓储接口（领域层定义，基础设施层以 OpenSearch 实现）。 */
public interface SearchRepository {

    SearchResult search(SearchCriteria criteria);

    /**
     * 按商品版本号幂等写入。
     * 实现必须使用外部版本号（version_type=external），使旧版本写入被引擎拒绝，
     * 从而天然支持 Kafka 重投与乱序消息丢弃。
     */
    void upsert(ProductDocument doc);

    void delete(String productId);
}
