package com.novashop.inventory.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.inventory.api.dto.StockView;
import com.novashop.inventory.application.command.ReserveStockCommand;
import com.novashop.inventory.application.handler.ReserveStockHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 库存内部 REST 控制器（骨架验证用）。
 * 生产环境 inventory 仅暴露 gRPC（contracts/proto/inventory/v1/inventory.proto），无对外 REST。
 */
@RestController
@RequestMapping("/internal/stock")
@RequiredArgsConstructor
public class InventoryController {

    private final ReserveStockHandler reserveStockHandler;

    @GetMapping("/{skuId}")
    public ApiResponse<StockView> getStock(@PathVariable String skuId) {
        // 骨架：预占 0 以触发查询并返回当前库存视图
        return ApiResponse.ok(reserveStockHandler.handle(ReserveStockCommand.builder()
                .orderId("none").skuId(skuId).quantity(0).build()));
    }

    @PostMapping("/reserve")
    public ApiResponse<StockView> reserve(@RequestBody ReserveStockCommand cmd) {
        return ApiResponse.ok(reserveStockHandler.handle(cmd));
    }
}
