package com.novashop.identity.infrastructure.security;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.application.port.RefreshTokenStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 内存刷新令牌存储，仅 local profile（无 Redis 时保持同一套应用逻辑可跑）。 */
@Component
@Profile("local")
public class InMemoryRefreshTokenStore implements RefreshTokenStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, String> refreshTokens = new ConcurrentHashMap<>();
    private final Set<String> revokedJti = ConcurrentHashMap.newKeySet();

    @Override
    public String issue(String userId) {
        byte[] bytes = new byte[48];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        refreshTokens.put(token, userId);
        return token;
    }

    @Override
    public String consume(String refreshToken) {
        String userId = refreshTokens.remove(refreshToken);
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "刷新令牌无效或已过期");
        }
        return userId;
    }

    @Override
    public void revokeAccessToken(String jti, Duration ttl) {
        if (jti != null) {
            revokedJti.add(jti);
        }
    }

    @Override
    public boolean isAccessTokenRevoked(String jti) {
        return jti != null && revokedJti.contains(jti);
    }
}
