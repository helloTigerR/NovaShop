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
        this(skuId, availableQuantity, 0);
    }

    private Stock(String skuId, int availableQuantity, int reservedQuantity) {
        this.skuId = skuId;
        this.availableQuantity = availableQuantity;
        this.reservedQuantity = reservedQuantity;
    }

    public static Stock reconstitute(String skuId, int availableQuantity, int reservedQuantity) {
        return new Stock(skuId, availableQuantity, reservedQuantity);
    }

    public void reserve(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("预占数量必须大于 0");
        }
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
