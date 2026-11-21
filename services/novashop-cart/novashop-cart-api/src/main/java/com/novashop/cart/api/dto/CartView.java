package com.novashop.cart.api.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 购物车视图。对应 contracts/openapi/cart.yaml CartView。 */
@Data
@Builder
public class CartView {
    private List<Item> items;
    private int totalCount;

    @Data
    @Builder
    public static class Item {
        private String skuId;
        private int quantity;
        private boolean selected;
    }
}
