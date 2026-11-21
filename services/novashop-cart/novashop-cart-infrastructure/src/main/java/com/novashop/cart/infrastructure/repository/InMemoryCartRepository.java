package com.novashop.cart.infrastructure.repository;

import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.repository.CartRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 购物车仓储内存实现（骨架阶段）。完整实现基于 Redis Hash，见 docs/06 §5。 */
@Repository
public class InMemoryCartRepository implements CartRepository {

    private final Map<String, Cart> store = new ConcurrentHashMap<>();

    @Override
    public Cart save(Cart cart) {
        store.put(cart.getUserId(), cart);
        return cart;
    }

    @Override
    public Optional<Cart> findByUserId(String userId) {
        return Optional.ofNullable(store.get(userId));
    }
}
