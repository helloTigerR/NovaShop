package com.novashop.identity.infrastructure.repository;

import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.repository.UserRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 用户仓储内存实现，仅 local profile 使用（脱离 PG 的快速开发）。docker/prod 用 JPA 实现。 */
@Repository
@Profile("local")
public class InMemoryUserRepository implements UserRepository {

    private final Map<String, User> store = new ConcurrentHashMap<>();

    /** 与 Flyway V1 种子用户一致，保证 local 与 docker 下 TC-01 行为相同。 */
    @jakarta.annotation.PostConstruct
    void seed() {
        store.put("1839201938472910001", new User("1839201938472910001", "zhangsan", "13800138000",
                "$2a$10$mKtvenq1rkUn0lDUC5OP6eDEDvSGYjUb6eCrPMR7oKjXgOPdjVhlC",
                "张三", null, Instant.parse("2026-11-01T00:00:00Z")));
    }

    @Override
    public User save(User user) {
        store.put(user.getUserId(), user);
        return user;
    }

    @Override
    public Optional<User> findById(String userId) {
        return Optional.ofNullable(store.get(userId));
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return store.values().stream().filter(u -> username.equals(u.getUsername())).findFirst();
    }

    @Override
    public Optional<User> findByPhone(String phone) {
        return store.values().stream().filter(u -> phone.equals(u.getPhone())).findFirst();
    }
}
