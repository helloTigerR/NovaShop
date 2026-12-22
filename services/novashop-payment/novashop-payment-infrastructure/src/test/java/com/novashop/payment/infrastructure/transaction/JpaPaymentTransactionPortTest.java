package com.novashop.payment.infrastructure.transaction;

import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.repository.OutboxRepository;
import com.novashop.payment.domain.repository.PaymentAlreadyExistsException;
import com.novashop.payment.domain.repository.PaymentChannelTxnConflictException;
import com.novashop.payment.domain.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaPaymentTransactionPortTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    private PaymentRepository repository;
    private OutboxRepository outboxRepository;
    private JpaPaymentTransactionPort transactions;

    @BeforeEach
    void setUp() {
        repository = mock(PaymentRepository.class);
        outboxRepository = mock(OutboxRepository.class);
        PlatformTransactionManager transactionManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };
        transactions = new JpaPaymentTransactionPort(repository, outboxRepository, transactionManager);
    }

    @Test
    void duplicateOrderConstraintBecomesPaymentAlreadyExists() {
        Payment requested = payment("pay-new", "order-1");
        when(repository.save(requested)).thenThrow(new DataIntegrityViolationException("duplicate order_id"));
        when(repository.findByOrderId("order-1"))
                .thenReturn(Optional.of(payment("pay-existing", "order-1")));

        assertThrows(PaymentAlreadyExistsException.class, () -> transactions.create(requested));
    }

    @Test
    void duplicateChannelTxnConstraintBecomesConflictWithoutOutbox() {
        Payment requested = payment("pay-new", "order-2");
        requested.markSucceeded("txn-1", NOW);
        when(repository.save(requested)).thenThrow(new DataIntegrityViolationException("duplicate channel_txn_id"));
        when(repository.findByOrderId("order-2")).thenReturn(Optional.empty());
        Payment existing = payment("pay-existing", "order-1");
        existing.markSucceeded("txn-1", NOW);
        when(repository.findByChannelTxnId("txn-1")).thenReturn(Optional.of(existing));

        assertThrows(PaymentChannelTxnConflictException.class,
                () -> transactions.markSucceeded(requested, mock(OutboxItem.class)));
        verify(outboxRepository, never()).save(any());
    }

    private static Payment payment(String paymentId, String orderId) {
        return Payment.create(paymentId, orderId, "user-1", 100L, "CNY", "MOCK",
                NOW, NOW.plusSeconds(1800));
    }
}
