package com.novashop.payment.grpc;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.payment.application.handler.CreatePaymentHandler;
import com.novashop.payment.application.handler.GetPaymentHandler;
import com.novashop.payment.infrastructure.repository.InMemoryOutboxRepository;
import com.novashop.payment.infrastructure.repository.InMemoryPaymentRepository;
import com.novashop.payment.infrastructure.transaction.InMemoryPaymentTransactionPort;
import com.novashop.payment.v1.CreatePaymentRequest;
import com.novashop.payment.v1.CreatePaymentResponse;
import com.novashop.payment.v1.GetPaymentRequest;
import com.novashop.payment.v1.PaymentChannel;
import com.novashop.payment.v1.PaymentServiceGrpc;
import com.novashop.payment.v1.PaymentStatus;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentGrpcServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    private InMemoryPaymentRepository repository;
    private Server server;
    private ManagedChannel channel;
    private PaymentServiceGrpc.PaymentServiceBlockingStub client;

    @BeforeEach
    void setUp() throws IOException {
        repository = new InMemoryPaymentRepository();
        ClockProvider clock = new ClockProvider(Clock.fixed(NOW, ZoneOffset.UTC));
        CreatePaymentHandler createHandler = new CreatePaymentHandler(repository,
                new InMemoryPaymentTransactionPort(repository, new InMemoryOutboxRepository()),
                new SnowflakeIdGenerator(7), clock);
        PaymentGrpcService service = new PaymentGrpcService(createHandler, new GetPaymentHandler(repository));

        String name = "payment-test-" + System.nanoTime();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(service).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        client = PaymentServiceGrpc.newBlockingStub(channel);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void sameOrderIdReturnsSamePaymentThroughRealGrpc() {
        CreatePaymentRequest request = CreatePaymentRequest.newBuilder()
                .setOrderId("order-1")
                .setUserId("user-1")
                .setAmount(19900L)
                .setCurrency("CNY")
                .setChannel(PaymentChannel.PAYMENT_CHANNEL_MOCK)
                .setIdempotencyKey("order-1")
                .build();

        CreatePaymentResponse first = client.createPayment(request);
        CreatePaymentResponse replay = client.createPayment(request);

        assertEquals(first.getPaymentId(), replay.getPaymentId());
        assertEquals(PaymentStatus.PAYMENT_STATUS_PENDING, first.getStatus());
        assertEquals(NOW.plusSeconds(1800).getEpochSecond(), first.getExpireAt().getSeconds());
        assertEquals("MOCK", first.getPayParamsOrThrow("channel"));
        assertEquals("mock://pay/" + first.getPaymentId(), first.getPayParamsOrThrow("payUrl"));
        assertEquals(first.getPaymentId(),
                repository.findByOrderId("order-1").orElseThrow().getPaymentId());
    }

    @Test
    void getPaymentReturnsPersistedFieldsThroughRealGrpc() {
        String paymentId = client.createPayment(CreatePaymentRequest.newBuilder()
                .setOrderId("order-1")
                .setUserId("user-1")
                .setAmount(19900L)
                .setCurrency("CNY")
                .setChannel(PaymentChannel.PAYMENT_CHANNEL_MOCK)
                .build()).getPaymentId();

        com.novashop.payment.v1.PaymentView view = client.getPayment(GetPaymentRequest.newBuilder()
                .setPaymentId(paymentId)
                .build()).getPayment();

        assertEquals(paymentId, view.getPaymentId());
        assertEquals("order-1", view.getOrderId());
        assertEquals(PaymentChannel.PAYMENT_CHANNEL_MOCK, view.getChannel());
        assertEquals(19900L, view.getAmount());
        assertEquals("CNY", view.getCurrency());
        assertEquals(PaymentStatus.PAYMENT_STATUS_PENDING, view.getStatus());
        assertEquals(NOW.getEpochSecond(), view.getCreatedAt().getSeconds());
        assertFalse(view.hasSucceededAt());
        assertTrue(view.getChannelTxnId().isEmpty());
    }

    @Test
    void missingPaymentMapsToNotFound() {
        StatusRuntimeException error = assertThrows(StatusRuntimeException.class,
                () -> client.getPayment(GetPaymentRequest.newBuilder().setPaymentId("missing").build()));

        assertEquals(Status.Code.NOT_FOUND, error.getStatus().getCode());
        assertTrue(error.getStatus().getDescription().contains("PaymentNotFoundException"));
    }
}
