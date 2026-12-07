package com.novashop.identity.infrastructure.outbox;

import com.novashop.identity.application.port.UserEventPublisher;
import com.novashop.identity.domain.model.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** local profile：无 Kafka，仅记录日志，保持注册链路可独立运行。 */
@Slf4j
@Component
@Profile("local")
public class NoopUserEventPublisher implements UserEventPublisher {

    @Override
    public void publishUserRegistered(User user) {
        log.info("[local] skip event publish: novashop.identity.user.registered.v1 userId={}", user.getUserId());
    }
}
