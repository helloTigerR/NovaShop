package com.novashop.cart.infrastructure.repository;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.model.CartItem;
import com.novashop.cart.domain.repository.CartRepository;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** Redis 主存储：Hash 保存条目，ZSet 保存最近操作时间，写后刷新 30 天 TTL。 */
@Repository
@Profile("docker")
public class RedisCartRepository implements CartRepository {

    static final Duration CART_TTL = Duration.ofDays(30);
    private static final Duration LOCK_TTL = Duration.ofSeconds(10);
    private static final Duration LOCK_WAIT = Duration.ofSeconds(3);
    private static final String ITEMS_PREFIX = "ns:dev:cart:items:";
    private static final String RECENT_PREFIX = "ns:dev:cart:recent:";
    private static final String LOCK_PREFIX = "ns:dev:cart:lock:";
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisCartRepository(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public Cart save(Cart cart) {
        String itemsKey = ITEMS_PREFIX + cart.getUserId();
        String recentKey = RECENT_PREFIX + cart.getUserId();
        List<CartItem> items = cart.getItems();
        if (items.isEmpty()) {
            deleteByUserId(cart.getUserId());
            return cart;
        }

        Set<String> currentSkus = new HashSet<>();
        for (CartItem item : items) {
            currentSkus.add(item.getSkuId());
        }
        Set<Object> staleFields = new HashSet<>(redis.opsForHash().keys(itemsKey));
        staleFields.removeAll(currentSkus);
        if (!staleFields.isEmpty()) {
            redis.opsForHash().delete(itemsKey, staleFields.toArray());
        }

        // 同一用户所有读写均经过 withLock，重建 ZSet 不会让服务内查询看到中间状态。
        redis.delete(recentKey);
        for (CartItem item : items) {
            redis.opsForHash().put(itemsKey, item.getSkuId(), serialize(item));
            redis.opsForZSet().add(recentKey, item.getSkuId(), toScore(item.getRecentAt()));
        }
        redis.expire(itemsKey, CART_TTL);
        redis.expire(recentKey, CART_TTL);
        return cart;
    }

    @Override
    public Optional<Cart> findByUserId(String userId) {
        Map<Object, Object> entries = redis.opsForHash().entries(ITEMS_PREFIX + userId);
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Double> scores = new HashMap<>();
        Set<ZSetOperations.TypedTuple<String>> tuples =
                redis.opsForZSet().rangeWithScores(RECENT_PREFIX + userId, 0, -1);
        if (tuples != null) {
            for (ZSetOperations.TypedTuple<String> tuple : tuples) {
                scores.put(tuple.getValue(), tuple.getScore());
            }
        }

        List<CartItem> items = new ArrayList<>();
        for (Map.Entry<Object, Object> entry : entries.entrySet()) {
            String skuId = String.valueOf(entry.getKey());
            ItemPayload payload = deserialize(String.valueOf(entry.getValue()));
            Instant addedAt = Instant.parse(payload.addedAt());
            Instant recentAt = fromScore(scores.get(skuId), addedAt);
            items.add(new CartItem(skuId, payload.quantity(), payload.selected(), addedAt, recentAt));
        }
        return Optional.of(new Cart(userId, items));
    }

    @Override
    public void deleteByUserId(String userId) {
        redis.delete(List.of(ITEMS_PREFIX + userId, RECENT_PREFIX + userId));
    }

    @Override
    public <T> T withLock(String userId, Supplier<T> action) {
        String key = LOCK_PREFIX + userId;
        String token = UUID.randomUUID().toString();
        long deadline = System.nanoTime() + LOCK_WAIT.toNanos();
        while (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, LOCK_TTL))) {
            if (System.nanoTime() >= deadline) {
                throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "购物车操作繁忙，请稍后重试");
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "购物车操作被中断");
            }
        }
        try {
            return action.get();
        } finally {
            redis.execute(UNLOCK_SCRIPT, List.of(key), token);
        }
    }

    private String serialize(CartItem item) {
        try {
            return objectMapper.writeValueAsString(new ItemPayload(item.getQuantity(), item.isSelected(),
                    item.getAddedAt().toString()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("购物车条目序列化失败", e);
        }
    }

    private ItemPayload deserialize(String json) {
        try {
            return objectMapper.readValue(json, ItemPayload.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("购物车条目数据损坏", e);
        }
    }

    private static double toScore(Instant instant) {
        return instant.getEpochSecond() * 1_000_000.0 + instant.getNano() / 1_000;
    }

    private static Instant fromScore(Double score, Instant fallback) {
        if (score == null) {
            return fallback;
        }
        long micros = score.longValue();
        return Instant.ofEpochSecond(Math.floorDiv(micros, 1_000_000L),
                Math.floorMod(micros, 1_000_000L) * 1_000);
    }

    /** Redis Hash JSON 字段严格保持 qty/selected/addedAt。 */
    private record ItemPayload(@JsonProperty("qty") int quantity, boolean selected, String addedAt) {
    }
}
