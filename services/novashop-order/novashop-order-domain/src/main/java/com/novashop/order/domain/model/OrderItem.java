package com.novashop.order.domain.model;

import lombok.Value;

/**
 * 订单明细值对象（不可变）。含价格快照，下单后不可变。
 */
@Value
public class OrderItem {
    String skuId;
    String skuName;
    int quantity;
    long unitPriceAmount; // 分

    public long subtotalAmount() {
        return unitPriceAmount * quantity;
    }
}
