package com.novashop.identity.infrastructure.security;

import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.application.port.AccessTokenIssuer;
import com.novashop.identity.domain.model.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RS256 签发/校验往返与篡改拒绝。 */
class JjwtAccessTokenIssuerTest {

    private static JjwtAccessTokenIssuer issuer;
    private static KeyPair keyPair;

    @BeforeAll
    static void init() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keyPair = generator.generateKeyPair();
        String privatePem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
        String publicPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----";
        issuer = new JjwtAccessTokenIssuer(privatePem, publicPem);
    }

    @Test
    void issueAndVerifyRoundTrip() {
        User user = new User("u1", "zhangsan", "13800138000", "hash", "张三", null, Instant.now());

        AccessTokenIssuer.IssuedAccessToken issued = issuer.issue(user);
        assertNotNull(issued.token());
        assertEquals(900, issued.expiresIn());
        // JWT 三段式
        assertEquals(3, issued.token().split("\\.").length);

        AccessTokenIssuer.VerifiedToken verified = issuer.verify(issued.token());
        assertEquals("u1", verified.userId());
        assertEquals(issued.jti(), verified.jti());
    }

    @Test
    void tamperedTokenRejected() {
        User user = new User("u1", "zhangsan", "13800138000", "hash", null, null, Instant.now());
        String token = issuer.issue(user).token();
        String tampered = token.substring(0, token.length() - 6) + "AAAAAA";

        assertThrows(BusinessException.class, () -> issuer.verify(tampered));
    }

    @Test
    void garbageTokenRejected() {
        assertThrows(BusinessException.class, () -> issuer.verify("not-a-jwt"));
    }

    @Test
    void tokenSignedWithDifferentKeyRejected() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair other = generator.generateKeyPair();
        JjwtAccessTokenIssuer otherIssuer = new JjwtAccessTokenIssuer(
                "-----BEGIN PRIVATE KEY-----\n"
                        + Base64.getEncoder().encodeToString(other.getPrivate().getEncoded())
                        + "\n-----END PRIVATE KEY-----",
                "-----BEGIN PUBLIC KEY-----\n"
                        + Base64.getEncoder().encodeToString(other.getPublic().getEncoded())
                        + "\n-----END PUBLIC KEY-----");
        User user = new User("u1", "zhangsan", "13800138000", "hash", null, null, Instant.now());
        String foreignToken = otherIssuer.issue(user).token();

        assertThrows(BusinessException.class, () -> issuer.verify(foreignToken));
    }

    @Test
    void pemWithEscapedNewlinesAccepted() {
        String escapedPrivate = "-----BEGIN PRIVATE KEY-----\\n"
                + Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded())
                + "\\n-----END PRIVATE KEY-----";
        String escapedPublic = "-----BEGIN PUBLIC KEY-----\\n"
                + Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded())
                + "\\n-----END PUBLIC KEY-----";
        JjwtAccessTokenIssuer fromEnv = new JjwtAccessTokenIssuer(escapedPrivate, escapedPublic);

        User user = new User("u9", "wangwu", "13700137000", "hash", null, null, Instant.now());
        String token = fromEnv.issue(user).token();
        assertTrue(issuer.verify(token).userId().equals("u9"));
    }
}
