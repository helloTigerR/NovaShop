package com.novashop.cart.domain.repository;

import com.novashop.cart.domain.model.Cart;

import java.util.Optional;
import java.util.function.Supplier;

/** 购物车仓储接口；withLock 保护读取、领域修改、写回及幂等记录的完整临界区。 */
public interface CartRepository {

    Cart save(Cart cart);

    Optional<Cart> findByUserId(String userId);

    void deleteByUserId(String userId);

    <T> T withLock(String userId, Supplier<T> action);
}
