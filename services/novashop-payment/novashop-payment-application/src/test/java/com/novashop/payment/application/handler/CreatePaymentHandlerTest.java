package com.novashop.payment.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.payment.application.command.CreatePaymentCommand;
import com.novashop.payment.application.command.CreatePaymentResult;
import com.novashop.payment.application.port.PaymentTransactionPort;
import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.domain.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CreatePaymentHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    private FakePaymentRepository repository;
    private CreatePaymentHandler handler;

    @BeforeEach
    void setUp() {
        repository = new FakePaymentRepository();
        handler = new CreatePaymentHandler(repository, new FakeTransactionPort(repository),
                new SnowflakeIdGenerator(7), new ClockProvider(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    void sameOrderIdReturnsSamePaymentIdIdempotently() {
        CreatePaymentCommand command = CreatePaymentCommand.builder()
                .orderId("order-1").userId("user-1").amount(100L).currency("CNY").channel("MOCK").build();

        CreatePaymentResult first = handler.handle(command);
        CreatePaymentResult second = handler.handle(command);

        assertNotNull(first.getPaymentId());
        assertEquals(first.getPaymentId(), second.getPaymentId());
        assertEquals(PaymentStatus.PENDING, first.getStatus());
        assertEquals(1, repository.byId.size());
    }

    private static class FakePaymentRepository implements PaymentRepository {
        final Map<String, Payment> byId = new HashMap<>();
        final Map<String, Payment> byOrder = new HashMap<>();
        final Map<String, Payment> byTxn = new HashMap<>();

        @Override
        public synchronized Payment save(Payment payment) {
            byId.put(payment.getPaymentId(), payment);
            byOrder.put(payment.getOrderId(), payment);
            if (payment.getChannelTxnId() != null) {
                byTxn.put(payment.getChannelTxnId(), payment);
            }
            return payment;
        }

        @Override
        public Optional<Payment> findById(String paymentId) {
            return Optional.ofNullable(byId.get(paymentId));
        }

        @Override
        public Optional<Payment> findByOrderId(String orderId) {
            return Optional.ofNullable(byOrder.get(orderId));
        }

        @Override
        public Optional<Payment> findByChannelTxnId(String channelTxnId) {
            return channelTxnId == null ? Optional.empty() : Optional.ofNullable(byTxn.get(channelTxnId));
        }
    }

    private static class FakeTransactionPort implements PaymentTransactionPort {
        private final PaymentRepository repository;

        FakeTransactionPort(PaymentRepository repository) {
            this.repository = repository;
        }

        @Override
        public Payment create(Payment payment) {
            return repository.save(payment);
        }

        @Override
        public Payment markSucceeded(Payment payment, OutboxItem succeededEvent) {
            return repository.save(payment);
        }
    }
}
