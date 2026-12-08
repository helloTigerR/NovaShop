package com.novashop.cart.domain.model;

import lombok.Value;

import java.time.Instant;

/** 购物车条目值对象。addedAt 首次加入后不变，recentAt 驱动最近操作排序。 */
@Value
public class CartItem {
    String skuId;
    int quantity;
    boolean selected;
    Instant addedAt;
    Instant recentAt;
}
