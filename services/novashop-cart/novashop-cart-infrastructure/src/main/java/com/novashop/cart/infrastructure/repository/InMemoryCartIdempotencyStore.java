package com.novashop.cart.infrastructure.repository;

import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.port.CartIdempotencyStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** local 幂等实现，读取时按 24 小时过期。 */
@Component
@Profile("local")
public class InMemoryCartIdempotencyStore implements CartIdempotencyStore {

    private static final Duration TTL = Duration.ofHours(24);
    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    @Override
    public Optional<IdempotencyRecord> find(String userId, String idempotencyKey) {
        String key = key(userId, idempotencyKey);
        Entry entry = store.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt().isBefore(Instant.now())) {
            store.remove(key, entry);
            return Optional.empty();
        }
        return Optional.of(entry.record());
    }

    @Override
    public void save(String userId, String idempotencyKey, String fingerprint, CartView firstView) {
        store.put(key(userId, idempotencyKey),
                new Entry(new IdempotencyRecord(fingerprint, firstView), Instant.now().plus(TTL)));
    }

    private static String key(String userId, String idempotencyKey) {
        return userId + ":" + idempotencyKey;
    }

    private record Entry(IdempotencyRecord record, Instant expiresAt) {
    }
}
