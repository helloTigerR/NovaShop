package com.novashop.payment.infrastructure.nonce;

import com.novashop.payment.application.port.PaymentCallbackNonceStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** docker 基于 payment_callback_nonce 唯一键插入；冲突即重复 nonce。 */
@Component
@Profile("docker")
@RequiredArgsConstructor
public class JpaPaymentCallbackNonceStore implements PaymentCallbackNonceStore {

    private final PaymentCallbackNonceJpaRepository repository;

    @Override
    public boolean tryRegister(String channel, String nonce) {
        PaymentCallbackNonceJpaEntity entity = new PaymentCallbackNonceJpaEntity();
        entity.setChannel(channel);
        entity.setNonce(nonce);
        entity.setCreatedAt(Instant.now());
        try {
            repository.save(entity);
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }
}
