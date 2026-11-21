package com.novashop.identity.domain.repository;

import com.novashop.identity.domain.model.User;

import java.util.Optional;

/** 用户仓储接口（领域层定义，基础设施层实现）。 */
public interface UserRepository {

    User save(User user);

    Optional<User> findById(String userId);

    Optional<User> findByUsername(String username);

    Optional<User> findByPhone(String phone);
}
