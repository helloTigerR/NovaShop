package com.novashop.payment.infrastructure.security;

import com.novashop.payment.application.port.AccessTokenRevocationStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** local 进程内吊销名单。 */
@Component
@Profile("local")
public class InMemoryAccessTokenRevocationStore implements AccessTokenRevocationStore {

    private final Set<String> revokedJti = ConcurrentHashMap.newKeySet();

    @Override
    public boolean isRevoked(String jti) {
        return revokedJti.contains(jti);
    }
}
