package com.novashop.identity.infrastructure.security;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.application.port.RefreshTokenStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

/**
 * Redis 刷新令牌存储（docker/prod）。
 * <p>
 * 键规范（docs/06 Redis 键约定扩展）：
 * <ul>
 *   <li>刷新令牌：{@code ns:{env}:identity:refresh:{token}} → userId，TTL 30 天</li>
 *   <li>吊销名单：{@code ns:{env}:identity:revoked:{jti}} → 1，TTL=访问令牌剩余有效期</li>
 * </ul>
 * 刷新令牌单次有效：消费即删除，配合签发新令牌实现轮换。
 */
@Component
@Profile("docker")
@RequiredArgsConstructor
public class RedisRefreshTokenStore implements RefreshTokenStore {

    static final Duration REFRESH_TOKEN_TTL = Duration.ofDays(30);

    private static final String REFRESH_PREFIX = "ns:dev:identity:refresh:";
    private static final String REVOKED_PREFIX = "ns:dev:identity:revoked:";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;

    @Override
    public String issue(String userId) {
        byte[] bytes = new byte[48];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set(REFRESH_PREFIX + token, userId, REFRESH_TOKEN_TTL);
        return token;
    }

    @Override
    public String consume(String refreshToken) {
        String key = REFRESH_PREFIX + refreshToken;
        // GETDEL 保证并发下只有一个请求能取到，天然防重放
        String userId = redis.opsForValue().getAndDelete(key);
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "刷新令牌无效或已过期");
        }
        return userId;
    }

    @Override
    public void revokeAccessToken(String jti, Duration ttl) {
        if (jti == null || ttl == null || ttl.isNegative() || ttl.isZero()) {
            return;
        }
        redis.opsForValue().set(REVOKED_PREFIX + jti, "1", ttl);
    }

    @Override
    public boolean isAccessTokenRevoked(String jti) {
        return jti != null && Boolean.TRUE.equals(redis.hasKey(REVOKED_PREFIX + jti));
    }
}
