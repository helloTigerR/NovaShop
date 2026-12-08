package com.novashop.order.infrastructure.security;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtOrderAuthenticatorTest {

    private static KeyPair keyPair;
    private static JwtOrderAuthenticator authenticator;
    private static final Set<String> REVOKED = new HashSet<>();

    @BeforeAll
    static void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keyPair = generator.generateKeyPair();
        String publicPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----";
        authenticator = new JwtOrderAuthenticator(publicPem, REVOKED::contains);
    }

    @Test
    void validIdentityTokenUsesSubject() {
        String token = token("novashop.identity", "user-1", "jti-1", Instant.now().plusSeconds(900));
        assertEquals("user-1", authenticator.authenticate("Bearer " + token));
    }

    @Test
    void malformedWrongIssuerExpiredAndRevokedTokensAreUnauthorized() {
        assertUnauthorized(null);
        assertUnauthorized("Bearer malformed");
        assertUnauthorized("Bearer " + token("other", "user-1", "jti-2", Instant.now().plusSeconds(900)));
        assertUnauthorized("Bearer " + token("novashop.identity", "user-1", "jti-3", Instant.now().minusSeconds(1)));
        REVOKED.add("jti-revoked");
        assertUnauthorized("Bearer " + token("novashop.identity", "user-1", "jti-revoked",
                Instant.now().plusSeconds(900)));
    }

    @Test
    void missingJtiIsUnauthorized() {
        String token = Jwts.builder().issuer("novashop.identity").subject("user-1")
                .expiration(Date.from(Instant.now().plusSeconds(900)))
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256).compact();
        assertUnauthorized("Bearer " + token);
    }

    private static String token(String issuer, String subject, String jti, Instant expiresAt) {
        return Jwts.builder().issuer(issuer).subject(subject).id(jti)
                .expiration(Date.from(expiresAt))
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256).compact();
    }

    private static void assertUnauthorized(String authorization) {
        BusinessException error = assertThrows(BusinessException.class,
                () -> authenticator.authenticate(authorization));
        assertEquals(ErrorCode.UNAUTHORIZED, error.getErrorCode());
    }
}
