package com.novashop.cart.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 购物车聚合根（以 userId 为唯一键），承载数量、上限与选中规则。 */
@Getter
public class Cart {

    public static final int MAX_ITEMS = 200;
    public static final int MAX_QUANTITY = 999;

    private final String userId;
    private final List<CartItem> items;

    public Cart(String userId) {
        this(userId, List.of());
    }

    public Cart(String userId, Collection<CartItem> restoredItems) {
        this.userId = userId;
        this.items = new ArrayList<>(restoredItems);
    }

    public void addItem(String skuId, int quantity, Boolean selected, Instant now) {
        validateQuantity(quantity);
        CartItem existing = findItem(skuId);
        if (existing == null) {
            if (items.size() >= MAX_ITEMS) {
                throw new BusinessException(ErrorCode.CART_OVER_LIMIT, "购物车条目超上限（200）");
            }
            items.add(new CartItem(skuId, quantity, selected == null || selected, now, now));
            return;
        }
        long mergedQuantity = (long) existing.getQuantity() + quantity;
        if (mergedQuantity > MAX_QUANTITY) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "单条目数量不能超过 999");
        }
        replace(existing, new CartItem(skuId, (int) mergedQuantity,
                selected == null ? existing.isSelected() : selected, existing.getAddedAt(), now));
    }

    /** 返回是否有实际写操作；空 PATCH 仍校验条目存在，但不修改状态。 */
    public boolean updateItem(String skuId, Integer quantity, Boolean selected, Instant now) {
        CartItem existing = findItem(skuId);
        if (existing == null) {
            throw new BusinessException(ErrorCode.CART_ITEM_NOT_FOUND);
        }
        if (quantity == null && selected == null) {
            return false;
        }
        if (quantity != null) {
            validateQuantity(quantity);
        }
        replace(existing, new CartItem(skuId,
                quantity == null ? existing.getQuantity() : quantity,
                selected == null ? existing.isSelected() : selected,
                existing.getAddedAt(), now));
        return true;
    }

    /** skuIds 缺省或为空表示全部；不存在的 SKU 忽略，重复 ID 去重。 */
    public void select(Collection<String> skuIds, boolean selected, Instant now) {
        Set<String> targets = skuIds == null || skuIds.isEmpty() ? null : new HashSet<>(skuIds);
        List<CartItem> snapshot = List.copyOf(items);
        for (CartItem item : snapshot) {
            if ((targets == null || targets.contains(item.getSkuId())) && item.isSelected() != selected) {
                replace(item, new CartItem(item.getSkuId(), item.getQuantity(), selected,
                        item.getAddedAt(), now));
            }
        }
    }

    public void removeItem(String skuId) {
        items.removeIf(item -> item.getSkuId().equals(skuId));
    }

    public int totalSelectedCount() {
        return items.stream().filter(CartItem::isSelected).mapToInt(CartItem::getQuantity).sum();
    }

    /** 最近操作倒序；同时间按 SKU ID 升序保证稳定。 */
    public List<CartItem> getItems() {
        return items.stream()
                .sorted(Comparator.comparing(CartItem::getRecentAt).reversed()
                        .thenComparing(CartItem::getSkuId))
                .toList();
    }

    private CartItem findItem(String skuId) {
        return items.stream().filter(item -> item.getSkuId().equals(skuId)).findFirst().orElse(null);
    }

    private void replace(CartItem existing, CartItem replacement) {
        items.remove(existing);
        items.add(replacement);
    }

    private static void validateQuantity(int quantity) {
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "quantity 必须在 1 到 999 之间");
        }
    }
}
