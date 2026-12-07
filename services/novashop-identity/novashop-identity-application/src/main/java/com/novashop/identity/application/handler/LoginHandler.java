package com.novashop.identity.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.application.command.LoginCommand;
import com.novashop.identity.application.service.TokenPairFactory;
import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 登录处理器：账号密码校验 → 签发令牌对。
 * <p>
 * 安全约束：
 * <ul>
 *   <li>用户不存在与密码错误返回同一错误码 IDN-2003，避免账号枚举；</li>
 *   <li>用户不存在时也执行一次 BCrypt 比对，抹平时间侧信道。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class LoginHandler {

    /** 与真实哈希同强度的占位哈希，仅用于抹平"用户不存在"的时间差。 */
    private static final String DUMMY_HASH = "$2a$10$mKtvenq1rkUn0lDUC5OP6eDEDvSGYjUb6eCrPMR7oKjXgOPdjVhlC";
    private static final java.util.regex.Pattern PHONE = java.util.regex.Pattern.compile("^1[3-9]\\d{9}$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenPairFactory tokenPairFactory;

    public TokenResponse handle(LoginCommand cmd) {
        User user = lookup(cmd.getPrincipal()).orElse(null);
        String hash = user == null ? DUMMY_HASH : user.getPasswordHash();
        boolean matched = passwordEncoder.matches(cmd.getPassword(), hash);

        if (user == null || !matched) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (!user.isActive()) {
            throw new BusinessException(ErrorCode.USER_DISABLED);
        }
        return tokenPairFactory.issueFor(user);
    }

    private java.util.Optional<User> lookup(String principal) {
        if (principal != null && PHONE.matcher(principal).matches()) {
            return userRepository.findByPhone(principal);
        }
        return userRepository.findByUsername(principal);
    }
}
