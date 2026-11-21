package com.novashop.inventory.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.Getter;

/**
 * 库存聚合根（以 skuId 为键）。
 * 预占/释放/扣减必须通过领域方法，保证 available 与 reserved 一致（docs/06 §3）。
 */
@Getter
public class Stock {

    private final String skuId;
    private int availableQuantity;
    private int reservedQuantity;

    public Stock(String skuId, int availableQuantity) {
        this.skuId = skuId;
        this.availableQuantity = availableQuantity;
        this.reservedQuantity = 0;
    }

    public void reserve(int quantity) {
        if (availableQuantity < quantity) {
            throw new BusinessException(ErrorCode.STOCK_INSUFFICIENT,
                    String.format("sku %s 库存不足，可用 %d，预占 %d", skuId, availableQuantity, quantity));
        }
        availableQuantity -= quantity;
        reservedQuantity += quantity;
    }

    public void release(int quantity) {
        reservedQuantity -= quantity;
        availableQuantity += quantity;
    }

    public void deduct(int quantity) {
        reservedQuantity -= quantity;
    }
}
