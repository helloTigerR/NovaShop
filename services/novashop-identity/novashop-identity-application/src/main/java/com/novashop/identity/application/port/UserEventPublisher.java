package com.novashop.identity.application.port;

import com.novashop.identity.domain.model.User;

/** 领域事件发布端口。docker/prod 以 Outbox + Kafka 实现，local 为 no-op 记录。 */
public interface UserEventPublisher {

    /** 用户注册事件 novashop.identity.user.registered.v1（与调用方同事务）。 */
    void publishUserRegistered(User user);
}
