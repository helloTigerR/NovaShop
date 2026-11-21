package com.novashop.cart.domain.model;

import lombok.Value;

/** 购物车条目值对象。 */
@Value
public class CartItem {
    String skuId;
    int quantity;
    boolean selected;
}
