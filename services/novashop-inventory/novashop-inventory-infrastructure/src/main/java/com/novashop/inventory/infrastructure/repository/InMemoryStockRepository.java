package com.novashop.inventory.infrastructure.repository;

import com.novashop.inventory.domain.model.Stock;
import com.novashop.inventory.domain.repository.StockRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 库存仓储内存实现（骨架阶段）。 */
@Repository
public class InMemoryStockRepository implements StockRepository {

    private final Map<String, Stock> store = new ConcurrentHashMap<>();

    @Override
    public Stock save(Stock stock) {
        store.put(stock.getSkuId(), stock);
        return stock;
    }

    @Override
    public Optional<Stock> findBySkuId(String skuId) {
        return Optional.ofNullable(store.get(skuId));
    }
}
