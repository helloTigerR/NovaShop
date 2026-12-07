package com.novashop.identity.application.handler;

import com.novashop.identity.application.port.AccessTokenIssuer;
import com.novashop.identity.application.port.RefreshTokenStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** 登出：将当前访问令牌 jti 写入吊销名单，直至其自然过期。 */
@Component
@RequiredArgsConstructor
public class LogoutHandler {

    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenStore refreshTokenStore;

    public void handle(String accessToken) {
        AccessTokenIssuer.VerifiedToken verified = accessTokenIssuer.verify(accessToken);
        Duration ttl = Duration.between(Instant.now(), verified.expireAt());
        refreshTokenStore.revokeAccessToken(verified.jti(), ttl);
    }
}
