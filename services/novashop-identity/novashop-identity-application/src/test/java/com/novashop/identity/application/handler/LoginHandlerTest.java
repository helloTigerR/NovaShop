package com.novashop.identity.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.application.command.LoginCommand;
import com.novashop.identity.application.port.AccessTokenIssuer;
import com.novashop.identity.application.port.RefreshTokenStore;
import com.novashop.identity.application.service.TokenPairFactory;
import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.model.UserStatus;
import com.novashop.identity.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 登录处理器单测：成功、密码错误、账号枚举防护、禁用账号。 */
class LoginHandlerTest {

    private static final String RAW_PASSWORD = "P@ssw0rd123";

    private final PasswordEncoder encoder = new BCryptPasswordEncoder();
    private UserRepository userRepository;
    private AccessTokenIssuer accessTokenIssuer;
    private RefreshTokenStore refreshTokenStore;
    private LoginHandler loginHandler;
    private User activeUser;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        accessTokenIssuer = mock(AccessTokenIssuer.class);
        refreshTokenStore = mock(RefreshTokenStore.class);
        loginHandler = new LoginHandler(userRepository, encoder,
                new TokenPairFactory(accessTokenIssuer, refreshTokenStore));

        activeUser = new User("1839201938472910001", "zhangsan", "13800138000",
                encoder.encode(RAW_PASSWORD), "张三", null, Instant.now());

        when(accessTokenIssuer.issue(any())).thenReturn(
                new AccessTokenIssuer.IssuedAccessToken("access-jwt", "jti-1", 900,
                        Instant.now().plusSeconds(900)));
        when(refreshTokenStore.issue(any())).thenReturn("refresh-token");
    }

    @Test
    void loginWithUsernameSucceeds() {
        when(userRepository.findByUsername("zhangsan")).thenReturn(Optional.of(activeUser));

        TokenResponse response = loginHandler.handle(
                LoginCommand.builder().principal("zhangsan").password(RAW_PASSWORD).build());

        assertEquals("access-jwt", response.getAccessToken());
        assertEquals("refresh-token", response.getRefreshToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(900, response.getExpiresIn());
    }

    @Test
    void loginWithPhoneSucceeds() {
        when(userRepository.findByPhone("13800138000")).thenReturn(Optional.of(activeUser));

        TokenResponse response = loginHandler.handle(
                LoginCommand.builder().principal("13800138000").password(RAW_PASSWORD).build());

        assertNotNull(response.getAccessToken());
        verify(userRepository).findByPhone("13800138000");
        verify(userRepository, never()).findByUsername(any());
    }

    @Test
    void wrongPasswordRejected() {
        when(userRepository.findByUsername("zhangsan")).thenReturn(Optional.of(activeUser));

        BusinessException ex = assertThrows(BusinessException.class, () -> loginHandler.handle(
                LoginCommand.builder().principal("zhangsan").password("wrong-pass1").build()));

        assertEquals(ErrorCode.INVALID_CREDENTIALS, ex.getErrorCode());
        verify(accessTokenIssuer, never()).issue(any());
    }

    @Test
    void unknownAccountUsesSameErrorCodeAsWrongPassword() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> loginHandler.handle(
                LoginCommand.builder().principal("ghost").password(RAW_PASSWORD).build()));

        // 与密码错误同码，避免账号枚举
        assertEquals(ErrorCode.INVALID_CREDENTIALS, ex.getErrorCode());
    }

    @Test
    void disabledAccountRejected() {
        User disabled = User.reconstitute("u2", "lisi", "13900139000", encoder.encode(RAW_PASSWORD),
                "李四", null, UserStatus.DISABLED, Instant.now());
        when(userRepository.findByUsername("lisi")).thenReturn(Optional.of(disabled));

        BusinessException ex = assertThrows(BusinessException.class, () -> loginHandler.handle(
                LoginCommand.builder().principal("lisi").password(RAW_PASSWORD).build()));

        assertEquals(ErrorCode.USER_DISABLED, ex.getErrorCode());
    }
}
