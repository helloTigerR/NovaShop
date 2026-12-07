package com.novashop.identity.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.application.port.AccessTokenIssuer;
import com.novashop.identity.application.port.RefreshTokenStore;
import com.novashop.identity.application.service.TokenPairFactory;
import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 刷新令牌轮换：旧令牌单次有效，重放必须失败。 */
class RefreshTokenHandlerTest {

    private UserRepository userRepository;
    private RefreshTokenStore refreshTokenStore;
    private RefreshTokenHandler refreshTokenHandler;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        // 用真实内存实现验证"消费即删除"的轮换语义
        refreshTokenStore = new FakeRefreshTokenStore();
        AccessTokenIssuer issuer = mock(AccessTokenIssuer.class);
        when(issuer.issue(any())).thenReturn(
                new AccessTokenIssuer.IssuedAccessToken("new-access", "jti-2", 900,
                        Instant.now().plusSeconds(900)));
        refreshTokenHandler = new RefreshTokenHandler(refreshTokenStore, userRepository,
                new TokenPairFactory(issuer, refreshTokenStore));

        User user = new User("u1", "zhangsan", "13800138000", "hash", "张三", null, Instant.now());
        when(userRepository.findById("u1")).thenReturn(Optional.of(user));
    }

    @Test
    void refreshRotatesTokenAndOldTokenCannotBeReplayed() {
        String oldRefresh = refreshTokenStore.issue("u1");

        var first = refreshTokenHandler.handle(oldRefresh);
        assertEquals("new-access", first.getAccessToken());
        assertNotEquals(oldRefresh, first.getRefreshToken());

        // 重放旧刷新令牌 → 401
        BusinessException ex = assertThrows(BusinessException.class,
                () -> refreshTokenHandler.handle(oldRefresh));
        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());

        // 新令牌仍可用
        var second = refreshTokenHandler.handle(first.getRefreshToken());
        assertEquals("new-access", second.getAccessToken());
    }

    @Test
    void unknownRefreshTokenRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> refreshTokenHandler.handle("nonexistent-token"));
        assertEquals(ErrorCode.UNAUTHORIZED, ex.getErrorCode());
    }

    /** 与 Redis 实现同语义的内存 fake：消费即删除，保证单次有效。 */
    private static final class FakeRefreshTokenStore implements RefreshTokenStore {
        private final java.util.Map<String, String> tokens = new java.util.concurrent.ConcurrentHashMap<>();
        private int sequence = 0;

        @Override
        public String issue(String userId) {
            String token = "refresh-" + (++sequence);
            tokens.put(token, userId);
            return token;
        }

        @Override
        public String consume(String refreshToken) {
            String userId = tokens.remove(refreshToken);
            if (userId == null) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED, "刷新令牌无效或已过期");
            }
            return userId;
        }

        @Override
        public void revokeAccessToken(String jti, java.time.Duration ttl) {
        }

        @Override
        public boolean isAccessTokenRevoked(String jti) {
            return false;
        }
    }
}
