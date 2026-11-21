package com.novashop.identity.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.api.dto.UserView;
import com.novashop.identity.application.command.RegisterCommand;
import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 注册命令处理器。
 * <p>
 * 完整流程（docs/09）：唯一性校验 → 密码 BCrypt 哈希 → 落库 → 签发 RS256 JWT → 发 user.registered 事件。
 * 本骨架以 mock 哈希与 mock token 实现可启动链路。
 */
@Component
@RequiredArgsConstructor
public class RegisterHandler {

    private final UserRepository userRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public UserView handle(RegisterCommand cmd) {
        userRepository.findByUsername(cmd.getUsername()).ifPresent(u -> {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS, "用户名已被注册");
        });
        userRepository.findByPhone(cmd.getPhone()).ifPresent(u -> {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS, "手机号已被注册");
        });

        String userId = idGenerator.nextIdString();
        // 骨架：未真正哈希；完整实现用 BCryptPasswordEncoder
        User user = new User(userId, cmd.getUsername(), cmd.getPhone(), "hash:" + cmd.getPassword(),
                cmd.getNickname(), null, clock.now());
        userRepository.save(user);

        return UserView.builder()
                .userId(user.getUserId())
                .username(user.getUsername())
                .phone(user.getPhone())
                .nickname(user.getNickname())
                .avatarUrl(user.getAvatarUrl())
                .createdAt(user.getCreatedAt())
                .build();
    }

    public TokenResponse issueToken(String userId) {
        // 骨架：返回 mock token；完整实现由 JwtTokenIssuer 签发 RS256 JWT
        return TokenResponse.builder()
                .accessToken("mock-access-" + userId)
                .refreshToken("mock-refresh-" + userId)
                .tokenType("Bearer")
                .expiresIn(900)
                .build();
    }
}
