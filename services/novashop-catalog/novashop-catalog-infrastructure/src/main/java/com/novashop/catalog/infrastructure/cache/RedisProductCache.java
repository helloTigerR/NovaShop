package com.novashop.catalog.infrastructure.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.catalog.api.dto.ProductDetail;
import com.novashop.catalog.application.port.ProductCache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 商品详情 Redis 缓存（docker/prod）。
 * 键：{@code ns:{env}:catalog:product:{productId}}，TTL 300s + 0~60s 随机抖动防雪崩（docs/06）。
 * 缓存失败仅降级为穿透到 DB，绝不影响主流程。
 */
@Slf4j
@Component
@Profile("docker")
@RequiredArgsConstructor
public class RedisProductCache implements ProductCache {

    private static final String KEY_PREFIX = "ns:dev:catalog:product:";
    private static final Duration BASE_TTL = Duration.ofSeconds(300);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    @Override
    public Optional<ProductDetail> get(String productId) {
        try {
            String json = redis.opsForValue().get(KEY_PREFIX + productId);
            if (json == null) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, ProductDetail.class));
        } catch (Exception e) {
            log.warn("product cache read failed, fallback to DB: productId={} reason={}", productId, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void put(ProductDetail detail) {
        try {
            Duration ttl = BASE_TTL.plusSeconds(ThreadLocalRandom.current().nextInt(60));
            redis.opsForValue().set(KEY_PREFIX + detail.getProductId(),
                    objectMapper.writeValueAsString(detail), ttl);
        } catch (Exception e) {
            log.warn("product cache write failed: productId={} reason={}", detail.getProductId(), e.getMessage());
        }
    }

    @Override
    public void evict(String productId) {
        try {
            redis.delete(KEY_PREFIX + productId);
        } catch (Exception e) {
            log.warn("product cache evict failed: productId={} reason={}", productId, e.getMessage());
        }
    }
}
