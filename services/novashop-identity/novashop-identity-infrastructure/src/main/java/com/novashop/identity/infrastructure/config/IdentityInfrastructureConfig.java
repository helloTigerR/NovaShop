package com.novashop.identity.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 基础设施层 Bean 装配。 */
@Configuration
public class IdentityInfrastructureConfig {

    /** BCrypt（强度 10），仅用于密码哈希与校验，不引入 Spring Security 过滤链。 */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
