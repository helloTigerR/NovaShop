package com.novashop.cart.infrastructure.security;

import com.novashop.cart.application.port.AccessTokenRevocationStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** local 无共享 Redis 时使用进程内吊销名单。 */
@Component
@Profile("local")
public class InMemoryAccessTokenRevocationStore implements AccessTokenRevocationStore {

    private final Set<String> revokedJti = ConcurrentHashMap.newKeySet();

    @Override
    public boolean isRevoked(String jti) {
        return revokedJti.contains(jti);
    }
}
