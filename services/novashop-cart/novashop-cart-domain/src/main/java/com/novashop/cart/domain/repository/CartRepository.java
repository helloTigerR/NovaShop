package com.novashop.cart.domain.repository;

import com.novashop.cart.domain.model.Cart;

import java.util.Optional;

/** 购物车仓储接口（领域层定义，基础设施层实现；完整实现基于 Redis）。 */
public interface CartRepository {

    Cart save(Cart cart);

    Optional<Cart> findByUserId(String userId);
}
