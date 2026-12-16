package com.novashop.inventory.application.handler;

import com.novashop.inventory.application.DeductStockResult;
import com.novashop.inventory.application.command.DeductStockCommand;
import com.novashop.inventory.domain.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 扣减已预占库存命令处理器；底层仓储保证严格幂等。 */
@Component
@RequiredArgsConstructor
public class DeductStockHandler {

    private final StockRepository stockRepository;

    public DeductStockResult handle(DeductStockCommand cmd) {
        if (cmd == null || cmd.getOrderId() == null || cmd.getOrderId().isBlank()) {
            throw new IllegalArgumentException("orderId 不能为空");
        }
        boolean deducted = stockRepository.deductByOrderId(cmd.getOrderId());
        return new DeductStockResult(deducted);
    }
}
