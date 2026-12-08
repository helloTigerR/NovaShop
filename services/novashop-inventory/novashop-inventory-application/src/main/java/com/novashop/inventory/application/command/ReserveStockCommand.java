package com.novashop.inventory.application.command;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 预占库存命令（应用层输入；对应 gRPC ReserveStock）。 */
@Data
@Builder
public class ReserveStockCommand {
    private String orderId;
    private List<Item> items;
    private long expireSeconds;

    @Data
    @AllArgsConstructor
    public static class Item {
        private String skuId;
        private int quantity;
    }
}
