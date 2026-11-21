package com.novashop.identity.infrastructure.repository;

import com.novashop.identity.domain.model.User;
import com.novashop.identity.domain.repository.UserRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 用户仓储内存实现（骨架阶段）。完整实现基于 JPA/MyBatis，见 docs/06。 */
@Repository
public class InMemoryUserRepository implements UserRepository {

    private final Map<String, User> store = new ConcurrentHashMap<>();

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
