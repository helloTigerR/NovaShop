package com.novashop.cart.application.service;

import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.domain.model.Cart;

/** 领域模型到核心购物车视图的统一映射。 */
public final class CartViewMapper {

    private CartViewMapper() {
    }

    public static CartView toView(Cart cart) {
        return CartView.builder()
                .items(cart.getItems().stream()
                        .map(item -> CartView.Item.builder()
                                .skuId(item.getSkuId())
                                .quantity(item.getQuantity())
                                .selected(item.isSelected())
                                .addedAt(item.getAddedAt())
                                .build())
                        .toList())
                .totalSelectedCount(cart.totalSelectedCount())
                .build();
    }
}
