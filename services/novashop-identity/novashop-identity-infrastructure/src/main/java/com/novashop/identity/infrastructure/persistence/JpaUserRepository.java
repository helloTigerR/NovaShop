package com.novashop.identity.infrastructure.persistence;

import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.model.UserStatus;
import com.novashop.identity.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 用户仓储 JPA 实现（docker/prod profile）。
 * local profile 使用 {@code InMemoryUserRepository}，便于脱离中间件开发。
 */
@Repository
@Profile("docker")
@RequiredArgsConstructor
public class JpaUserRepository implements UserRepository {

    private final UserJpaRepository jpa;

    @Override
    public User save(User user) {
        return toDomain(jpa.save(toEntity(user)));
    }

    @Override
    public Optional<User> findById(String userId) {
        return jpa.findById(userId).map(JpaUserRepository::toDomain);
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return jpa.findByUsername(username).map(JpaUserRepository::toDomain);
    }

    @Override
    public Optional<User> findByPhone(String phone) {
        return jpa.findByPhone(phone).map(JpaUserRepository::toDomain);
    }

    private static UserJpaEntity toEntity(User u) {
        UserJpaEntity e = new UserJpaEntity();
        e.setUserId(u.getUserId());
        e.setUsername(u.getUsername());
        e.setPhone(u.getPhone());
        e.setPasswordHash(u.getPasswordHash());
        e.setNickname(u.getNickname());
        e.setAvatarUrl(u.getAvatarUrl());
        e.setStatus(u.getStatus().name());
        e.setCreatedAt(u.getCreatedAt());
        return e;
    }

    private static User toDomain(UserJpaEntity e) {
        return User.reconstitute(e.getUserId(), e.getUsername(), e.getPhone(), e.getPasswordHash(),
                e.getNickname(), e.getAvatarUrl(), UserStatus.valueOf(e.getStatus()), e.getCreatedAt());
    }
}
