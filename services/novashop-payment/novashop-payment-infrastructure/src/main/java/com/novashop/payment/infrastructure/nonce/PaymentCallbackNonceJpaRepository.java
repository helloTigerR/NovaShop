package com.novashop.payment.infrastructure.nonce;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentCallbackNonceJpaRepository
        extends JpaRepository<PaymentCallbackNonceJpaEntity, PaymentCallbackNonceJpaEntity.Key> {
}
