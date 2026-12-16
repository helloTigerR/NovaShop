package com.novashop.inventory.application.command;

import lombok.Builder;
import lombok.Data;

/** 扣减库存命令（应用层输入；对应 gRPC DeductStock）。 */
@Data
@Builder
public class DeductStockCommand {
    private String orderId;
}
