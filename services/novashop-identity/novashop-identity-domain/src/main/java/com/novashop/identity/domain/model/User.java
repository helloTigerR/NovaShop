package com.novashop.identity.domain.model;

import lombok.Getter;

import java.time.Instant;

/**
 * 用户聚合根。
 * <p>
 * DDD 规则：状态变更通过领域方法（如 {@link #disable()}），禁止外部直接 set。
 * 密码哈希在创建时固化，禁止明文存储。
 */
@Getter
public class User {

    private final String userId;
    private final String username;
    private final String phone;
    private final String passwordHash;
    private String nickname;
    private String avatarUrl;
    private UserStatus status;
    private final Instant createdAt;

    public User(String userId, String username, String phone, String passwordHash,
                String nickname, String avatarUrl, Instant createdAt) {
        this.userId = userId;
        this.username = username;
        this.phone = phone;
        this.passwordHash = passwordHash;
        this.nickname = nickname;
        this.avatarUrl = avatarUrl;
        this.status = UserStatus.ACTIVE;
        this.createdAt = createdAt;
    }

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    public void disable() {
        this.status = UserStatus.DISABLED;
    }
}
