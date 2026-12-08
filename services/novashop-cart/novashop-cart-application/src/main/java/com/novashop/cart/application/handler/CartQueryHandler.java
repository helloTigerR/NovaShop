package com.novashop.cart.application.handler;

import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.service.CartViewMapper;
import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.repository.CartRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 查询购物车；只读操作不刷新 Redis TTL。 */
@Component
@RequiredArgsConstructor
public class CartQueryHandler {

    private final CartRepository cartRepository;

    public CartView get(String userId) {
        return cartRepository.withLock(userId, () -> cartRepository.findByUserId(userId)
                .map(CartViewMapper::toView)
                .orElseGet(() -> CartViewMapper.toView(new Cart(userId))));
    }
}
