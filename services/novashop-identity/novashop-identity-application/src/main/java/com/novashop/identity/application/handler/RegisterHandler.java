package com.novashop.identity.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.application.command.RegisterCommand;
import com.novashop.identity.application.port.UserEventPublisher;
import com.novashop.identity.application.service.TokenPairFactory;
import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 注册命令处理器（docs/09 注册流程）。
 * <p>
 * 唯一性预检 → BCrypt 哈希 → 落库 + Outbox 事件（同事务）→ 签发令牌对。
 * 唯一索引兜底并发注册：捕获唯一约束冲突转为 409，而非 500。
 */
@Component
@RequiredArgsConstructor
public class RegisterHandler {

    private final UserRepository userRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;
    private final PasswordEncoder passwordEncoder;
    private final UserEventPublisher eventPublisher;
    private final TokenPairFactory tokenPairFactory;

    @Transactional
    public TokenResponse handle(RegisterCommand cmd) {
        userRepository.findByUsername(cmd.getUsername()).ifPresent(u -> {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS, "用户名已被注册");
        });
        userRepository.findByPhone(cmd.getPhone()).ifPresent(u -> {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS, "手机号已被注册");
        });

        User user = new User(idGenerator.nextIdString(), cmd.getUsername(), cmd.getPhone(),
                passwordEncoder.encode(cmd.getPassword()), cmd.getNickname(), null, clock.now());
        try {
            userRepository.save(user);
            // 与落库同事务：任一失败整体回滚，杜绝"有用户无事件"
            eventPublisher.publishUserRegistered(user);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS, "用户名或手机号已被注册");
        }

        return tokenPairFactory.issueFor(user);
    }
}
