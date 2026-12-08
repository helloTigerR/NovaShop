package com.novashop.cart.infrastructure.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.port.CartIdempotencyStore;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/** (userId, Idempotency-Key) 维度保存请求指纹与首次 CartView，24 小时有效。 */
@Component
@Profile("docker")
public class RedisCartIdempotencyStore implements CartIdempotencyStore {

    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final String PREFIX = "ns:dev:cart:idempotency:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisCartIdempotencyStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<IdempotencyRecord> find(String userId, String idempotencyKey) {
        String json = redis.opsForValue().get(key(userId, idempotencyKey));
        if (json == null) {
            return Optional.empty();
        }
        try {
            StoredRecord stored = objectMapper.readValue(json, StoredRecord.class);
            return Optional.of(new IdempotencyRecord(stored.fingerprint(), stored.view()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("购物车幂等记录数据损坏", e);
        }
    }

    @Override
    public void save(String userId, String idempotencyKey, String fingerprint, CartView firstView) {
        try {
            String json = objectMapper.writeValueAsString(new StoredRecord(fingerprint, firstView));
            redis.opsForValue().set(key(userId, idempotencyKey), json, IDEMPOTENCY_TTL);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("购物车幂等记录序列化失败", e);
        }
    }

    private static String key(String userId, String idempotencyKey) {
        return PREFIX + userId + ":" + idempotencyKey;
    }

    private record StoredRecord(String fingerprint, CartView view) {
    }
}
