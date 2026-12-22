package com.novashop.payment.infrastructure.repository;

import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.repository.PaymentAlreadyExistsException;
import com.novashop.payment.domain.repository.PaymentChannelTxnConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertThrows;

class InMemoryPaymentRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    private InMemoryPaymentRepository repository;

    @BeforeEach
    void setUp() {
        repository = new InMemoryPaymentRepository();
    }

    @Test
    void duplicateOrderIdIsRejected() {
        repository.save(payment("pay-1", "order-1"));

        assertThrows(PaymentAlreadyExistsException.class,
                () -> repository.save(payment("pay-2", "order-1")));
    }

    @Test
    void duplicateChannelTxnIdIsRejected() {
        Payment first = payment("pay-1", "order-1");
        first.markSucceeded("txn-1", NOW);
        repository.save(first);
        Payment second = payment("pay-2", "order-2");
        second.markSucceeded("txn-1", NOW);

        assertThrows(PaymentChannelTxnConflictException.class, () -> repository.save(second));
    }

    private static Payment payment(String paymentId, String orderId) {
        return Payment.create(paymentId, orderId, "user-1", 100L, "CNY", "MOCK",
                NOW, NOW.plusSeconds(1800));
    }
}
