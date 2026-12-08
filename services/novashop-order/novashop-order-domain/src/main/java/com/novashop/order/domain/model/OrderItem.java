package com.novashop.order.domain.model;

import lombok.Value;

/** 订单明细值对象，保存下单时真实 SKU 名称和单价快照。 */
@Value
public class OrderItem {
    String skuId;
    String skuName;
    int quantity;
    long unitPriceAmount;

    public static OrderItem reconstitute(String skuId, String skuName, int quantity, long unitPriceAmount) {
        return new OrderItem(skuId, skuName, quantity, unitPriceAmount);
    }

    public long subtotalAmount() {
        return Math.multiplyExact(unitPriceAmount, quantity);
    }
}
