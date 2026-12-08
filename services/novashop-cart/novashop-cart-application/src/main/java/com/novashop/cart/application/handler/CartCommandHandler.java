package com.novashop.cart.application.handler;

import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.service.CartViewMapper;
import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.repository.CartRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;

/** 除加购外的购物车写操作。 */
@Component
@RequiredArgsConstructor
public class CartCommandHandler {

    private final CartRepository cartRepository;

    public CartView update(String userId, String skuId, Integer quantity, Boolean selected) {
        return cartRepository.withLock(userId, () -> {
            Cart cart = cartRepository.findByUserId(userId).orElse(new Cart(userId));
            if (cart.updateItem(skuId, quantity, selected, Instant.now())) {
                cartRepository.save(cart);
            }
            return CartViewMapper.toView(cart);
        });
    }

    public CartView select(String userId, Collection<String> skuIds, boolean selected) {
        return cartRepository.withLock(userId, () -> {
            Cart cart = cartRepository.findByUserId(userId).orElse(new Cart(userId));
            cart.select(skuIds, selected, Instant.now());
            if (!cart.getItems().isEmpty()) {
                cartRepository.save(cart);
            }
            return CartViewMapper.toView(cart);
        });
    }

    public void deleteItem(String userId, String skuId) {
        cartRepository.withLock(userId, () -> {
            cartRepository.findByUserId(userId).ifPresent(cart -> {
                cart.removeItem(skuId);
                cartRepository.save(cart);
            });
            return null;
        });
    }

    public void clear(String userId) {
        cartRepository.withLock(userId, () -> {
            cartRepository.deleteByUserId(userId);
            return null;
        });
    }
}
