package com.novashop.payment.infrastructure.nonce;

import com.novashop.payment.application.port.PaymentCallbackNonceStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** local 进程内 nonce 去重。 */
@Component
@Profile("local")
public class InMemoryPaymentCallbackNonceStore implements PaymentCallbackNonceStore {

    private final Set<String> seen = ConcurrentHashMap.newKeySet();

    @Override
    public boolean tryRegister(String channel, String nonce) {
        return seen.add(channel + "\0" + nonce);
    }
}
