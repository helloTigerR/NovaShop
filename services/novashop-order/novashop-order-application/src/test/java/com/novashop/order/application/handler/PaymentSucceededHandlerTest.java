package com.novashop.order.application.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.application.port.StockDeductionPort;
import com.novashop.order.application.service.OrderEventFactory;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderItem;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentSucceededHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

    private FakeOrderRepository repository;
    private FakeTransactions transactions;
    private FakeStockDeduction stockDeduction;
    private PaymentSucceededHandler handler;

    @BeforeEach
    void setUp() {
        repository = new FakeOrderRepository();
        transactions = new FakeTransactions(repository);
        stockDeduction = new FakeStockDeduction();
        handler = new PaymentSucceededHandler(repository, transactions, stockDeduction,
                new OrderEventFactory(new ObjectMapper()));
    }

    @Test
    void payingOrderDeductsMarksPaidAndPublishesOrderPaidEvent() throws Exception {
        repository.save(payingOrder("order-1"));
        Instant paidAt = NOW.plusSeconds(60);

        handler.handle("order-1", "pay-1", paidAt);

        Order stored = repository.findById("order-1").orElseThrow();
        assertEquals(OrderStatus.PAID, stored.getStatus());
        assertEquals(paidAt, stored.getPaidAt());
        assertEquals(1, stockDeduction.calls);
        assertEquals(1, transactions.events.size());

        OutboxItem event = transactions.events.getFirst();
        assertEquals(OrderEventFactory.ORDER_PAID, event.getEventType());

        JsonNode envelope = new ObjectMapper().readTree(event.getPayload());
        assertEquals("1.0", envelope.get("specversion").asText());
        assertEquals("novashop.order.order.paid.v1", envelope.get("type").asText());
        assertEquals("novashop.order", envelope.get("source").asText());
        assertEquals("orders/order-1", envelope.get("subject").asText());
        assertEquals(paidAt.toString(), envelope.get("time").asText());

        JsonNode data = envelope.get("data");
        assertEquals("order-1", data.get("orderId").asText());
        assertEquals("user-1", data.get("userId").asText());
        assertEquals("pay-1", data.get("paymentId").asText());
        assertEquals(100L, data.get("payableAmount").asLong());
        assertEquals("CNY", data.get("currency").asText());
        assertEquals(paidAt.toString(), data.get("paidAt").asText());
        // schema required 字段之外不应有额外属性
        assertEquals(6, data.size());
    }

    @Test
    void alreadyPaidOrderIsIdempotentNoDeductAndNoNewEvent() {
        repository.save(payingOrder("order-2"));
        Instant paidAt = NOW.plusSeconds(60);

        handler.handle("order-2", "pay-1", paidAt);
        handler.handle("order-2", "pay-1", paidAt);

        assertEquals(OrderStatus.PAID, repository.findById("order-2").orElseThrow().getStatus());
        assertEquals(1, stockDeduction.calls);
        assertEquals(1, transactions.events.size());
    }

    @Test
    void redeliveryAfterOrderCommitFailureRetriesDeductAndCompletesOrder() {
        repository.save(payingOrder("order-3"));
        transactions.failNextMarkPaid = true;
        Instant paidAt = NOW.plusSeconds(60);

        assertThrows(IllegalStateException.class, () -> handler.handle("order-3", "pay-1", paidAt));
        assertEquals(OrderStatus.PAYING, repository.findById("order-3").orElseThrow().getStatus());
        assertEquals(1, stockDeduction.calls);
        assertEquals(0, transactions.events.size());

        handler.handle("order-3", "pay-1", paidAt);

        assertEquals(OrderStatus.PAID, repository.findById("order-3").orElseThrow().getStatus());
        assertEquals(2, stockDeduction.calls);
        assertEquals(1, transactions.events.size());
    }

    private static Order payingOrder(String orderId) {
        Order order = new Order(orderId, "user-1",
                List.of(new OrderItem("sku-1", "名称", 1, 100L)),
                "key-" + orderId, "hash", "addr-1", "备注", "CNY", NOW, NOW.plusSeconds(1800));
        order.markStockReserved("reservation-" + orderId);
        order.initiatePayment("pay-1", NOW);
        return order;
    }

    private static final class FakeStockDeduction implements StockDeductionPort {
        private int calls;

        @Override
        public boolean deduct(String orderId) {
            calls++;
            return true;
        }
    }

    private static final class FakeTransactions implements OrderTransactionPort {
        private final FakeOrderRepository repository;
        private final List<OutboxItem> events = new ArrayList<>();
        private boolean failNextMarkPaid;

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
            if (failNextMarkPaid) {
                failNextMarkPaid = false;
                throw new IllegalStateException("模拟订单提交失败");
            }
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
