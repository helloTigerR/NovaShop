package com.novashop.cart.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CartTest {

    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant T1 = T0.plusSeconds(1);
    private static final Instant T2 = T0.plusSeconds(2);

    @Test
    void addMergesQuantityAndPreservesAddedAtAndSelection() {
        Cart cart = new Cart("u1");
        cart.addItem("sku-a", 2, null, T0);
        cart.updateItem("sku-a", null, false, T1);
        cart.addItem("sku-a", 3, null, T2);

        CartItem item = cart.getItems().getFirst();
        assertEquals(5, item.getQuantity());
        assertFalse(item.isSelected());
        assertEquals(T0, item.getAddedAt());
        assertEquals(T2, item.getRecentAt());

        cart.addItem("sku-b", 1, null, T2);
        assertTrue(cart.getItems().stream().filter(i -> i.getSkuId().equals("sku-b"))
                .findFirst().orElseThrow().isSelected());
    }

    @Test
    void distinctSkuLimitIsTwoHundred() {
        Cart cart = new Cart("u1");
        for (int i = 0; i < 200; i++) {
            cart.addItem("sku-" + i, 1, true, T0);
        }

        BusinessException ex = assertThrows(BusinessException.class,
                () -> cart.addItem("sku-overflow", 1, true, T1));
        assertEquals(ErrorCode.CART_OVER_LIMIT, ex.getErrorCode());
        assertEquals(200, cart.getItems().size());
    }

    @Test
    void quantityUpperBoundIncludesMergedQuantity() {
        Cart cart = new Cart("u1");
        cart.addItem("sku-a", 999, true, T0);

        BusinessException mergeError = assertThrows(BusinessException.class,
                () -> cart.addItem("sku-a", 1, true, T1));
        assertEquals(ErrorCode.BAD_REQUEST, mergeError.getErrorCode());
        assertEquals(999, cart.getItems().getFirst().getQuantity());
        assertThrows(BusinessException.class, () -> cart.updateItem("sku-a", 1000, null, T1));
        assertThrows(BusinessException.class, () -> cart.updateItem("sku-a", 0, null, T1));
    }

    @Test
    void patchAndBatchSelectionMaintainSelectedQuantity() {
        Cart cart = new Cart("u1");
        cart.addItem("sku-a", 2, true, T0);
        cart.addItem("sku-b", 3, false, T0);
        assertEquals(2, cart.totalSelectedCount());

        cart.updateItem("sku-b", 4, true, T1);
        assertEquals(6, cart.totalSelectedCount());
        Instant recentAt = cart.getItems().getFirst().getRecentAt();
        assertFalse(cart.updateItem("sku-b", null, null, T2));
        assertEquals(recentAt, cart.getItems().getFirst().getRecentAt());

        cart.select(List.of("sku-a", "sku-a", "missing"), false, T2);
        assertEquals(4, cart.totalSelectedCount());
        cart.select(List.of(), true, T2);
        assertEquals(6, cart.totalSelectedCount());

        BusinessException missing = assertThrows(BusinessException.class,
                () -> cart.updateItem("missing", null, null, T2));
        assertEquals(ErrorCode.CART_ITEM_NOT_FOUND, missing.getErrorCode());
    }

    @Test
    void itemsUseRecentTimeDescendingAndSkuAsStableTieBreak() {
        Cart cart = new Cart("u1");
        cart.addItem("sku-b", 1, true, T0);
        cart.addItem("sku-a", 1, true, T0);
        cart.addItem("sku-c", 1, true, T1);
        assertEquals(List.of("sku-c", "sku-a", "sku-b"),
                cart.getItems().stream().map(CartItem::getSkuId).toList());

        cart.addItem("sku-b", 1, null, T2);
        assertEquals(List.of("sku-b", "sku-c", "sku-a"),
                cart.getItems().stream().map(CartItem::getSkuId).toList());
    }
}
