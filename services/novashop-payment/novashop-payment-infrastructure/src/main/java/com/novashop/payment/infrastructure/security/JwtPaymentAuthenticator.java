package com.novashop.payment.infrastructure.security;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.payment.application.port.AccessTokenRevocationStore;
import com.novashop.payment.application.port.PaymentAuthenticator;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** 校验 RS256、issuer、sub/jti/exp，并检查 identity 吊销名单。失败抛 IDN-2001。 */
@Component
public class JwtPaymentAuthenticator implements PaymentAuthenticator {

    private final PublicKey publicKey;
    private final AccessTokenRevocationStore revocationStore;

    public JwtPaymentAuthenticator(@Value("${novashop.jwt.public-key}") String publicKeyPem,
                                   AccessTokenRevocationStore revocationStore) {
        this.publicKey = parsePublicKey(publicKeyPem);
        this.revocationStore = revocationStore;
    }

    @Override
    public String authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少 Bearer 访问令牌");
        }
        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(publicKey)
                    .requireIssuer("novashop.identity")
                    .build()
                    .parseSignedClaims(authorization.substring(7).trim())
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
