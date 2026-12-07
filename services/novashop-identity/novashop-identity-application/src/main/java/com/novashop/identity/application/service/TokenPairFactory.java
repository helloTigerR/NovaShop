package com.novashop.identity.application.service;

import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.application.port.AccessTokenIssuer;
import com.novashop.identity.application.port.RefreshTokenStore;
import com.novashop.identity.domain.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 令牌对组装：RS256 访问令牌 + 不透明刷新令牌（30 天，单次有效）。 */
@Component
@RequiredArgsConstructor
public class TokenPairFactory {

    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenStore refreshTokenStore;

    public TokenResponse issueFor(User user) {
        AccessTokenIssuer.IssuedAccessToken access = accessTokenIssuer.issue(user);
        String refresh = refreshTokenStore.issue(user.getUserId());
        return TokenResponse.builder()
                .accessToken(access.token())
                .refreshToken(refresh)
                .tokenType("Bearer")
                .expiresIn(access.expiresIn())
                .build();
    }
}
