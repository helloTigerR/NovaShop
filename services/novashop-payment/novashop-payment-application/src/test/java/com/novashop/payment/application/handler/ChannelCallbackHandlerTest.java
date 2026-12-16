package com.novashop.payment.application.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.payment.application.command.ChannelCallbackCommand;
import com.novashop.payment.application.port.PaymentCallbackNonceStore;
import com.novashop.payment.application.port.PaymentTransactionPort;
import com.novashop.payment.application.service.HmacSignatureVerifier;
import com.novashop.payment.application.service.PaymentEventFactory;
import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.domain.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChannelCallbackHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    private static final String SECRET = "dev-mock-secret";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FakePaymentRepository repository;
    private FakeTransactionPort transactionPort;
    private FakeNonceStore nonceStore;
    private HmacSignatureVerifier verifier;
    private ChannelCallbackHandler handler;

    @BeforeEach
    void setUp() {
        repository = new FakePaymentRepository();
        transactionPort = new FakeTransactionPort(repository);
        nonceStore = new FakeNonceStore();
        verifier = new HmacSignatureVerifier(SECRET);
        PaymentEventFactory eventFactory = new PaymentEventFactory(MAPPER);
        handler = new ChannelCallbackHandler(repository, transactionPort, eventFactory,
                nonceStore, verifier, new ClockProvider(Clock.fixed(NOW, ZoneOffset.UTC)));
        // 预置一笔 PENDING 支付单
        repository.save(Payment.create("pay-1", "order-1", "user-1", 100L, "CNY", "MOCK",
                NOW, NOW.plusSeconds(1800)));
    }

    @Test
    void correctSignatureSucceedsAndWritesExactlyOneOutbox() throws Exception {
        handler.handle(command("MOCK-1", "nonce-1"));

        assertEquals(PaymentStatus.SUCCEEDED, repository.findById("pay-1").orElseThrow().getStatus());
        assertEquals(1, transactionPort.events.size());
        OutboxItem event = transactionPort.events.get(0);
        assertEquals(PaymentEventFactory.PAYMENT_SUCCEEDED, event.getEventType());
        assertEquals("payment", event.getAggregateType());
        assertEquals("pay-1", event.getAggregateId());

        JsonNode payload = MAPPER.readTree(event.getPayload());
        assertEquals("1.0", payload.get("specversion").asText());
        assertEquals(PaymentEventFactory.PAYMENT_SUCCEEDED, payload.get("type").asText());
        assertEquals("novashop.payment", payload.get("source").asText());
        assertEquals("payments/pay-1", payload.get("subject").asText());
        assertNotNull(payload.get("time").asText());
        assertNotNull(payload.get("traceparent").asText());
        JsonNode data = payload.get("data");
        assertEquals("pay-1", data.get("paymentId").asText());
        assertEquals("order-1", data.get("orderId").asText());
        assertEquals("user-1", data.get("userId").asText());
        assertEquals(100, data.get("amount").asLong());
        assertEquals("CNY", data.get("currency").asText());
        assertEquals("MOCK", data.get("channel").asText());
        assertEquals("MOCK-1", data.get("channelTxnId").asText());
        assertNotNull(data.get("paidAt").asText());
    }

    @Test
    void wrongSignatureThrowsPay6003AndNoOutbox() {
        ChannelCallbackCommand cmd = command("MOCK-1", "nonce-1");
        ChannelCallbackCommand tampered = cmd.toBuilder().signature("bad-signature").build();

        BusinessException ex = assertThrows(BusinessException.class, () -> handler.handle(tampered));
        assertEquals(ErrorCode.SIGNATURE_INVALID, ex.getErrorCode());
        assertEquals(0, transactionPort.events.size());
        assertEquals(PaymentStatus.PENDING, repository.findById("pay-1").orElseThrow().getStatus());
    }

    @Test
    void timestampOutOfWindowThrows400() {
        ChannelCallbackCommand cmd = command("MOCK-1", "nonce-1");
        String stale = String.valueOf(NOW.getEpochSecond() - 400);
        ChannelCallbackCommand staleCmd = cmd.toBuilder().timestamp(stale)
                .signature(verifier.sign(stale, "nonce-1", cmd.getRawBody())).build();

        BusinessException ex = assertThrows(BusinessException.class, () -> handler.handle(staleCmd));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
        assertEquals(0, transactionPort.events.size());
    }

    @Test
    void nonceDuplicateThrows400() {
        handler.handle(command("MOCK-1", "nonce-1"));
        assertEquals(1, transactionPort.events.size());

        // 相同 nonce、不同 channelTxnId：② 不命中，③ 去重命中 → 400
        BusinessException ex = assertThrows(BusinessException.class,
                () -> handler.handle(command("MOCK-2", "nonce-1")));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
        assertEquals(1, transactionPort.events.size());
    }

    @Test
    void sameChannelTxnIdReplayReturns200WithoutNewOutbox() {
        ChannelCallbackCommand first = command("MOCK-1", "nonce-1");
        handler.handle(first);
        assertEquals(1, transactionPort.events.size());

        // 同报文重放（同 channelTxnId + 同 nonce）：② 直接 ACK，不验签不写 Outbox
        handler.handle(command("MOCK-1", "nonce-1"));
        assertEquals(1, transactionPort.events.size());
        assertEquals(PaymentStatus.SUCCEEDED, repository.findById("pay-1").orElseThrow().getStatus());
    }

    private ChannelCallbackCommand command(String channelTxnId, String nonce) {
        String timestamp = String.valueOf(NOW.getEpochSecond());
        String rawBody = "{\"channelTxnId\":\"" + channelTxnId + "\",\"paymentId\":\"pay-1\","
                + "\"amount\":100,\"currency\":\"CNY\",\"status\":\"SUCCESS\",\"paidAt\":\"" + NOW + "\"}";
        return ChannelCallbackCommand.builder()
                .channel("MOCK")
                .channelTxnId(channelTxnId)
                .paymentId("pay-1")
                .amount(100L)
                .currency("CNY")
                .status("SUCCESS")
                .paidAt(NOW)
                .rawBody(rawBody)
                .timestamp(timestamp)
                .nonce(nonce)
                .signature(verifier.sign(timestamp, nonce, rawBody))
                .build();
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
        final List<OutboxItem> events = new ArrayList<>();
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
            Payment saved = repository.save(payment);
            events.add(succeededEvent);
            return saved;
        }
    }

    private static class FakeNonceStore implements PaymentCallbackNonceStore {
        final Set<String> seen = new HashSet<>();

        @Override
        public boolean tryRegister(String channel, String nonce) {
            return seen.add(channel + "\0" + nonce);
        }
    }
}
