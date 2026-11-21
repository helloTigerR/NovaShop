package com.novashop.inventory.api.dto;

import lombok.Builder;
import lombok.Data;

/** 库存视图（内部接口返回）。对应 contracts/proto/inventory/v1/inventory.proto。 */
@Data
@Builder
public class StockView {
    private String skuId;
    private int availableQuantity;
    private int reservedQuantity;
}
