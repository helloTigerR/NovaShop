package com.novashop.inventory.domain.repository;

import com.novashop.inventory.domain.model.Stock;

import java.util.Optional;

/** 库存仓储接口（领域层定义，基础设施层实现）。 */
public interface StockRepository {

    Stock save(Stock stock);

    Optional<Stock> findBySkuId(String skuId);
}
