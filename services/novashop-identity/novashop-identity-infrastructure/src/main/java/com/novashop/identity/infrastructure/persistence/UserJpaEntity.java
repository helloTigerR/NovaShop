package com.novashop.identity.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** users 表 JPA 映射（基础设施层，不泄漏到领域层）。 */
@Getter
@Setter
@Entity
@Table(name = "users")
public class UserJpaEntity {

    @Id
    @Column(name = "user_id", length = 32)
    private String userId;

    @Column(name = "username", nullable = false, length = 32)
    private String username;

    @Column(name = "phone", nullable = false, length = 16)
    private String phone;

    @Column(name = "password_hash", nullable = false, length = 64)
    private String passwordHash;

    @Column(name = "nickname", length = 32)
    private String nickname;

    @Column(name = "avatar_url", length = 255)
    private String avatarUrl;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
