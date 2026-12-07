package com.novashop.identity.infrastructure.security;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.application.port.AccessTokenIssuer;
import com.novashop.identity.domain.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

/**
 * RS256 访问令牌签发器（jjwt）。
 * <p>
 * 有效期 15 分钟（contracts/openapi/identity.yaml TokenPair.expiresIn=900）。
 * 私钥仅存在于 identity；公钥分发给网关/BFF 做离线校验（docs/03 密钥规范：私钥不入配置中心）。
 */
@Slf4j
@Component
public class JjwtAccessTokenIssuer implements AccessTokenIssuer {

    static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);

    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    public JjwtAccessTokenIssuer(@Value("${novashop.jwt.private-key}") String privateKeyPem,
                                 @Value("${novashop.jwt.public-key}") String publicKeyPem) {
        this.privateKey = parsePrivateKey(privateKeyPem);
        this.publicKey = parsePublicKey(publicKeyPem);
    }

    @Override
    public IssuedAccessToken issue(User user) {
        Instant now = Instant.now();
        Instant expireAt = now.plus(ACCESS_TOKEN_TTL);
        String jti = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .id(jti)
                .subject(user.getUserId())
                .issuer("novashop.identity")
                .claim("username", user.getUsername())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expireAt))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
        return new IssuedAccessToken(token, jti, ACCESS_TOKEN_TTL.toSeconds(), expireAt);
    }

    @Override
    public VerifiedToken verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(publicKey)
                    .requireIssuer("novashop.identity")
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return new VerifiedToken(claims.getSubject(), claims.getId(),
                    claims.getExpiration().toInstant());
        } catch (JwtException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "令牌过期或签名无效");
        }
    }

    private static PrivateKey parsePrivateKey(String pem) {
        try {
            byte[] der = Base64.getDecoder().decode(stripPem(pem));
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("JWT 私钥解析失败，请检查 novashop.jwt.private-key", e);
        }
    }

    private static PublicKey parsePublicKey(String pem) {
        try {
            byte[] der = Base64.getDecoder().decode(stripPem(pem));
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("JWT 公钥解析失败，请检查 novashop.jwt.public-key", e);
        }
    }

    private static String stripPem(String pem) {
        return pem.replace("\\n", "")
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
    }
}
