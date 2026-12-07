package com.novashop.identity.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.application.port.RefreshTokenStore;
import com.novashop.identity.application.service.TokenPairFactory;
import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 刷新令牌处理器：消费旧刷新令牌（单次有效）→ 签发新令牌对。
 * 旧令牌一经使用立即失效，重放将收到 IDN-2001。
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenHandler {

    private final RefreshTokenStore refreshTokenStore;
    private final UserRepository userRepository;
    private final TokenPairFactory tokenPairFactory;

    public TokenResponse handle(String refreshToken) {
        String userId = refreshTokenStore.consume(refreshToken);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "刷新令牌无效或已过期"));
        if (!user.isActive()) {
            throw new BusinessException(ErrorCode.USER_DISABLED);
        }
        return tokenPairFactory.issueFor(user);
    }
}
