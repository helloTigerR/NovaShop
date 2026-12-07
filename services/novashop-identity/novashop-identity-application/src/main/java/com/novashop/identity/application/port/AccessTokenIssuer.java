package com.novashop.identity.application.port;

import com.novashop.identity.domain.model.User;

import java.time.Instant;

/** 访问令牌签发与校验端口（应用层定义，基础设施层以 RS256 JWT 实现）。 */
public interface AccessTokenIssuer {

    IssuedAccessToken issue(User user);

    /** 校验签名与有效期；失败抛 {@code BusinessException(UNAUTHORIZED)}。 */
    VerifiedToken verify(String token);

    /** 签发结果。 */
    record IssuedAccessToken(String token, String jti, long expiresIn, Instant expireAt) {
    }

    /** 校验通过后的令牌上下文。 */
    record VerifiedToken(String userId, String jti, Instant expireAt) {
    }
}
