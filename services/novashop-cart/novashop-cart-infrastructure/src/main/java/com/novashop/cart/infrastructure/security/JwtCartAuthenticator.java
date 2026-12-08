package com.novashop.cart.infrastructure.security;

import com.novashop.cart.application.port.AccessTokenRevocationStore;
import com.novashop.cart.application.port.CartAuthenticator;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** 使用 identity 公钥校验 RS256、issuer、sub/jti/exp，并查询吊销名单。 */
@Component
public class JwtCartAuthenticator implements CartAuthenticator {

    private final PublicKey publicKey;
    private final AccessTokenRevocationStore revocationStore;

    public JwtCartAuthenticator(@Value("${novashop.jwt.public-key}") String publicKeyPem,
                                AccessTokenRevocationStore revocationStore) {
        this.publicKey = parsePublicKey(publicKeyPem);
        this.revocationStore = revocationStore;
    }

    @Override
    public String authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少 Bearer 访问令牌");
        }
        String token = authorization.substring(7).trim();
        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(publicKey)
                    .requireIssuer("novashop.identity")
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "令牌过期或签名无效");
        }
        if (claims.getSubject() == null || claims.getSubject().isBlank()
                || claims.getId() == null || claims.getId().isBlank()
                || claims.getExpiration() == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "令牌缺少必要声明");
        }
        if (revocationStore.isRevoked(claims.getId())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "令牌已被吊销");
        }
        return claims.getSubject();
    }

    private static PublicKey parsePublicKey(String pem) {
        try {
            String normalized = pem.replace("\\n", "")
                    .replaceAll("-----BEGIN [A-Z ]+-----", "")
                    .replaceAll("-----END [A-Z ]+-----", "")
                    .replaceAll("\\s", "");
            byte[] der = Base64.getDecoder().decode(normalized);
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("JWT 公钥解析失败，请检查 novashop.jwt.public-key", e);
        }
    }
}
