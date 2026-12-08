package com.novashop.cart.application.port;

import com.novashop.cart.api.dto.CartView;

import java.util.Optional;

/** PUT 幂等记录端口；调用方必须在对应用户临界区内读写。 */
public interface CartIdempotencyStore {

    Optional<IdempotencyRecord> find(String userId, String idempotencyKey);

    void save(String userId, String idempotencyKey, String fingerprint, CartView firstView);

    record IdempotencyRecord(String fingerprint, CartView view) {
    }
}
