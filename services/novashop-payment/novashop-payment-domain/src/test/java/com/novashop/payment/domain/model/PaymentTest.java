package com.novashop.payment.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.payment.domain.repository.PaymentInvalidStateException;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    @Test
    void createBuildsPendingAndMarkSucceededIsIdempotentForSameTxn() {
        Payment payment = Payment.create("pay-1", "order-1", "user-1", 100L, "CNY", "MOCK",
                NOW, NOW.plusSeconds(1800));

        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        assertEquals("order-1", payment.getIdempotencyKey());
        assertEquals(0L, payment.getVersion());

        payment.markSucceeded("MOCK-1", NOW);
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        assertEquals("MOCK-1", payment.getChannelTxnId());
        assertEquals(NOW, payment.getSucceededAt());

        // 同 channelTxnId 重放：无操作、不抛异常、时间不变
        payment.markSucceeded("MOCK-1", NOW.plusSeconds(5));
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        assertEquals(NOW, payment.getSucceededAt());
    }

    @Test
    void markSucceededRejectsAlreadySucceededWithDifferentTxn() {
        Payment payment = Payment.create("pay-1", "order-1", "user-1", 100L, "CNY", "MOCK",
                NOW, NOW.plusSeconds(1800));
        payment.markSucceeded("MOCK-1", NOW);

        PaymentInvalidStateException ex = assertThrows(PaymentInvalidStateException.class,
                () -> payment.markSucceeded("MOCK-2", NOW));
        assertEquals(ErrorCode.PAYMENT_INVALID_STATE, ex.getErrorCode());
    }

    @Test
    void markSucceededRejectsNonPendingState() {
        Payment payment = Payment.create("pay-1", "order-1", "user-1", 100L, "CNY", "MOCK",
                NOW, NOW.plusSeconds(1800));
        payment.transition(PaymentStatus.FAILED);

        assertThrows(PaymentInvalidStateException.class,
                () -> payment.markSucceeded("MOCK-1", NOW));
    }

    @Test
    void transitionStillSupportsRefundFromSucceeded() {
        Payment payment = Payment.create("pay-1", "order-1", "user-1", 100L, "CNY", "MOCK",
                NOW, NOW.plusSeconds(1800));
        payment.markSucceeded("MOCK-1", NOW);
        payment.transition(PaymentStatus.REFUNDED);
        assertEquals(PaymentStatus.REFUNDED, payment.getStatus());
    }

    @Test
    void reconstitutePreservesSnapshotAndVersion() {
        Payment payment = Payment.reconstitute("pay-1", "order-1", "user-1", "order-1",
                100L, "CNY", "MOCK", "MOCK-1", PaymentStatus.SUCCEEDED,
                NOW, NOW.plusSeconds(1800), NOW, 3L);
        assertEquals(3L, payment.getVersion());
        assertEquals("MOCK-1", payment.getChannelTxnId());
        assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        assertEquals(NOW, payment.getSucceededAt());
    }
}
