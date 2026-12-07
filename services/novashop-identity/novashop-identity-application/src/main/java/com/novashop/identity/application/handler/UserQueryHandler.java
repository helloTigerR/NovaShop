package com.novashop.identity.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.api.dto.UserView;
import com.novashop.identity.application.port.AccessTokenIssuer;
import com.novashop.identity.application.port.RefreshTokenStore;
import com.novashop.identity.application.service.UserViewMapper;
import com.novashop.identity.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 用户资料查询：当前用户（Bearer）与按 ID 查询。 */
@Component
@RequiredArgsConstructor
public class UserQueryHandler {

    private final UserRepository userRepository;
    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenStore refreshTokenStore;

    /** 解析并校验访问令牌（含吊销名单检查），返回用户上下文。 */
    public AccessTokenIssuer.VerifiedToken authenticate(String accessToken) {
        AccessTokenIssuer.VerifiedToken verified = accessTokenIssuer.verify(accessToken);
        if (refreshTokenStore.isAccessTokenRevoked(verified.jti())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "令牌已被吊销");
        }
        return verified;
    }

    public UserView me(String accessToken) {
        AccessTokenIssuer.VerifiedToken verified = authenticate(accessToken);
        return userRepository.findById(verified.userId())
                .map(UserViewMapper::toView)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }

    public UserView byId(String accessToken, String userId) {
        authenticate(accessToken);
        return userRepository.findById(userId)
                .map(UserViewMapper::toView)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }
}
