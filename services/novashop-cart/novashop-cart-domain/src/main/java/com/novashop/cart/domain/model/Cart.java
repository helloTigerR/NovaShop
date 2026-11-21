package com.novashop.cart.domain.model;

import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

/**
 * 购物车聚合根（以 userId 为唯一键）。
 * 主存储为 Redis（docs/06 §5），骨架阶段落内存。
 */
@Getter
public class Cart {

    private final String userId;
    private final List<CartItem> items = new ArrayList<>();

    public Cart(String userId) {
        this.userId = userId;
    }

    public void addItem(String skuId, int quantity) {
        items.stream().filter(i -> i.getSkuId().equals(skuId)).findFirst().ifPresentOrElse(
                existing -> {
                    items.remove(existing);
                    items.add(new CartItem(skuId, existing.getQuantity() + quantity, true));
                },
                () -> items.add(new CartItem(skuId, quantity, true)));
    }

    public int totalCount() {
        return items.stream().mapToInt(CartItem::getQuantity).sum();
    }
}
