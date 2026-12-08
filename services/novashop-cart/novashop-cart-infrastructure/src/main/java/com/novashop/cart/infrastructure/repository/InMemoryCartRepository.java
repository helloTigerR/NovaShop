package com.novashop.cart.infrastructure.repository;

import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.repository.CartRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/** local 内存实现，保留与 Redis 实现一致的用户级临界区语义。 */
@Repository
@Profile("local")
public class InMemoryCartRepository implements CartRepository {

    private final Map<String, Cart> store = new ConcurrentHashMap<>();
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    @Override
    public Cart save(Cart cart) {
        if (cart.getItems().isEmpty()) {
            store.remove(cart.getUserId());
        } else {
            store.put(cart.getUserId(), cart);
        }
        return cart;
    }

    @Override
    public Optional<Cart> findByUserId(String userId) {
        return Optional.ofNullable(store.get(userId));
    }

    @Override
    public void deleteByUserId(String userId) {
        store.remove(userId);
    }

    @Override
    public <T> T withLock(String userId, Supplier<T> action) {
        ReentrantLock lock = locks.computeIfAbsent(userId, ignored -> new ReentrantLock());
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }
}
