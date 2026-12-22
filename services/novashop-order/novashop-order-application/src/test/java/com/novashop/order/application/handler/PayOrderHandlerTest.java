package com.novashop.order.application.handler;

import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.order.api.dto.PaymentIntentView;
import com.novashop.order.application.command.PayOrderCommand;
import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.application.port.PaymentCreationPort;
import com.novashop.order.application.port.PaymentCreationPort.CreateCommand;
import com.novashop.order.application.port.PaymentCreationPort.CreatedPayment;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderItem;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PayOrderHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

    private FakeOrderRepository repository;
    private FakeTransactions transactions;
    private FakePaymentCreation payment;
    private PayOrderHandler handler;

    @BeforeEach
    void setUp() {
        repository = new FakeOrderRepository();
        transactions = new FakeTransactions(repository);
        payment = new FakePaymentCreation();
        handler = new PayOrderHandler(repository, transactions, payment,
                new ClockProvider(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    void stockReservedOrderInitiatesPaymentAndMovesToPaying() {
        repository.save(stockReservedOrder("order-1"));

        PaymentIntentView view = handler.handle(PayOrderCommand.builder()
                .orderId("order-1").userId("user-1").build());

        assertEquals("pay-1", view.getPaymentId());
        assertEquals("order-1", view.getOrderId());
        assertEquals("PENDING", view.getStatus());
        assertEquals("MOCK", view.getChannel());
        assertEquals(100L, view.getAmount());
        assertEquals("CNY", view.getCurrency());

        Order stored = repository.findById("order-1").orElseThrow();
        assertEquals(OrderStatus.PAYING, stored.getStatus());
        assertEquals("pay-1", stored.getPaymentId());
        assertEquals(1, payment.calls.size());
        assertEquals("order-1", payment.calls.getFirst().orderId());
        assertEquals("order-1", payment.calls.getFirst().idempotencyKey());
    }

    @Test
    void nonStockReservedOrderRejectedWithOrd5001AndNoPaymentCall() {
        Order created = new Order("order-2", "user-1",
                List.of(new OrderItem("sku-1", "名称", 1, 100L)),
                "key-2", "hash", "addr-1", "备注", "CNY", NOW, NOW.plusSeconds(1800));
        repository.save(created);

        BusinessException error = assertThrows(BusinessException.class,
                () -> handler.handle(PayOrderCommand.builder().orderId("order-2").userId("user-1").build()));
        assertEquals(ErrorCode.ORDER_INVALID_STATE, error.getErrorCode());
        assertTrue(payment.calls.isEmpty());
        assertEquals(OrderStatus.CREATED, repository.findById("order-2").orElseThrow().getStatus());
    }

    @Test
    void nonOwnedOrderRejectedAsUnauthorizedAndNoPaymentCall() {
        repository.save(stockReservedOrder("order-4"));

        BusinessException error = assertThrows(BusinessException.class,
                () -> handler.handle(PayOrderCommand.builder().orderId("order-4").userId("user-2").build()));

        assertEquals(ErrorCode.UNAUTHORIZED, error.getErrorCode());
        assertTrue(payment.calls.isEmpty());
        assertEquals(OrderStatus.STOCK_RESERVED, repository.findById("order-4").orElseThrow().getStatus());
    }

    @Test
    void paymentDownstreamBecomesServiceUnavailable() {
        repository.save(stockReservedOrder("order-3"));
        payment.nextFailure = new DownstreamUnavailableException("payment", null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> handler.handle(PayOrderCommand.builder().orderId("order-3").userId("user-1").build()));
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, error.getErrorCode());
        assertEquals(OrderStatus.STOCK_RESERVED, repository.findById("order-3").orElseThrow().getStatus());
    }

    private static Order stockReservedOrder(String orderId) {
        Order order = new Order(orderId, "user-1",
                List.of(new OrderItem("sku-1", "名称", 1, 100L)),
                "key-" + orderId, "hash", "addr-1", "备注", "CNY", NOW, NOW.plusSeconds(1800));
        order.markStockReserved("reservation-" + orderId);
        return order;
    }

    private static final class FakePaymentCreation implements PaymentCreationPort {
        private final List<CreateCommand> calls = new ArrayList<>();
        private RuntimeException nextFailure;

        @Override
        public CreatedPayment create(CreateCommand command) {
            calls.add(command);
            if (nextFailure != null) {
                RuntimeException failure = nextFailure;
                nextFailure = null;
                throw failure;
            }
            return new CreatedPayment("pay-1", NOW.plusSeconds(1800));
        }
    }

    private static final class FakeTransactions implements OrderTransactionPort {
        private final FakeOrderRepository repository;
        private final List<OutboxItem> events = new ArrayList<>();

        private FakeTransactions(FakeOrderRepository repository) {
            this.repository = repository;
        }

        @Override
        public Order create(Order order, OutboxItem createdEvent) {
            Order saved = repository.save(order);
            events.add(createdEvent);
            return saved;
        }

        @Override
        public Order markStockReserved(Order order) {
            return repository.save(order);
        }

        @Override
        public Order markPaying(Order order) {
            return repository.save(order);
        }

        @Override
        public Order markPaid(Order order, OutboxItem outboxEvent) {
            Order saved = repository.save(order);
            events.add(outboxEvent);
            return saved;
        }

        @Override
        public Order closeForInsufficientStock(Order order, OutboxItem closedEvent) {
            Order saved = repository.save(order);
            events.add(closedEvent);
            return saved;
        }
    }

    private static final class FakeOrderRepository implements OrderRepository {
        private final Map<String, Order> store = new HashMap<>();

        @Override
        public Order save(Order order) {
            Order existing = store.get(order.getOrderId());
            long version = existing == null ? 0L : existing.getVersion() + 1;
            Order copy = copy(order, version);
            store.put(order.getOrderId(), copy);
            return copy(copy, copy.getVersion());
        }

        @Override
        public Optional<Order> findById(String orderId) {
            return Optional.ofNullable(store.get(orderId)).map(order -> copy(order, order.getVersion()));
        }

        @Override
        public Optional<Order> findByIdempotencyKey(String userId, String idempotencyKey) {
            return Optional.empty();
        }

        private static Order copy(Order order, long version) {
            return Order.reconstitute(order.getOrderId(), order.getUserId(), order.getItems(),
                    order.getIdempotencyKey(), order.getRequestHash(), order.getAddressId(),
                    order.getRemark(), order.getTotalAmount(), order.getPayableAmount(),
                    order.getCurrency(), order.getCreatedAt(), order.getExpireAt(), order.getStatus(),
                    order.getReservationId(), order.getCloseReason(), order.getPaymentId(),
                    order.getPaidAt(), version);
        }
    }
}
