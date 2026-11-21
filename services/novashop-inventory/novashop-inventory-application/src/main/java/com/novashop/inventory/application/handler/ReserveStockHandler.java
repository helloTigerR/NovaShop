package com.novashop.inventory.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.inventory.api.dto.StockView;
import com.novashop.inventory.application.command.ReserveStockCommand;
import com.novashop.inventory.domain.model.Stock;
import com.novashop.inventory.domain.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 预占库存命令处理器（对应 gRPC InventoryService.ReserveStock）。
 * 骨架以内存仓储实现，完整实现需保证单 sku 并发预占的一致性（docs/06 §3）。
 */
@Component
@RequiredArgsConstructor
public class ReserveStockHandler {

    private final StockRepository stockRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public StockView handle(ReserveStockCommand cmd) {
        Stock stock = stockRepository.findBySkuId(cmd.getSkuId())
                .orElseGet(() -> new Stock(cmd.getSkuId(), 1000)); // 骨架 mock 初始库存
        stock.reserve(cmd.getQuantity());
        stockRepository.save(stock);
        return StockView.builder()
                .skuId(stock.getSkuId())
                .availableQuantity(stock.getAvailableQuantity())
                .reservedQuantity(stock.getReservedQuantity())
                .build();
    }
}
