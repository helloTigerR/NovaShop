package com.novashop.payment.infrastructure.security;

import com.novashop.payment.application.port.AccessTokenRevocationStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** docker 环境复用 identity 写入的吊销键。 */
@Component
@Profile("docker")
@RequiredArgsConstructor
public class RedisAccessTokenRevocationStore implements AccessTokenRevocationStore {

    private static final String PREFIX = "ns:dev:identity:revoked:";
    private final StringRedisTemplate redis;

    @Override
    public boolean isRevoked(String jti) {
        return Boolean.TRUE.equals(redis.hasKey(PREFIX + jti));
    }
}
