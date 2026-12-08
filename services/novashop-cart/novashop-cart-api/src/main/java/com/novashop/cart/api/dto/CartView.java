package com.novashop.cart.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/** 购物车核心视图；商品名称、价格与金额由 bff-web 聚合。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CartView {
    private List<Item> items;
    private int totalSelectedCount;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private String skuId;
        private int quantity;
        private boolean selected;
        private Instant addedAt;
    }
}
