package com.novashop.inventory.application.command;

import lombok.Builder;
import lombok.Data;

/** 预占库存命令（应用层输入；对应 gRPC ReserveStock）。 */
@Data
@Builder
public class ReserveStockCommand {
    private String orderId;
    private String skuId;
    private int quantity;
}
