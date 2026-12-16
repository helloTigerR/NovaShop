package com.novashop.order.application.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.order.api.dto.OrderDetailResponse;
import com.novashop.order.api.dto.OrderResponse;
import com.novashop.order.application.command.CreateOrderCommand;
import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.exception.IdempotencyConflictException;
import com.novashop.order.application.exception.StockInsufficientException;
import com.novashop.order.application.port.CatalogPricingPort;
import com.novashop.order.application.port.InventoryReservationPort;
import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.application.service.OrderEventFactory;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderItem;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderAlreadyExistsException;
import com.novashop.order.domain.repository.OrderRepository;
import com.novashop.order.domain.repository.OrderVersionConflictException;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreateOrderHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

    private FakeOrderRepository repository;
    private FakeTransactions transactions;
    private FakeCatalog catalog;
    private FakeInventory inventory;
    private CreateOrderHandler handler;

    @BeforeEach
    void setUp() {
        repository = new FakeOrderRepository();
        transactions = new FakeTransactions(repository);
        catalog = new FakeCatalog();
        inventory = new FakeInventory();
        handler = new CreateOrderHandler(repository, transactions, catalog, inventory,
                new OrderEventFactory(new ObjectMapper()), new SnowflakeIdGenerator(1),
                new ClockProvider(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    void createsFromRealSnapshotsAndCanonicalizesDuplicateSkus() throws Exception {
        CreateOrderCommand first = command("key-1", List.of(item("sku-b", 2), item("sku-a", 1), item("sku-b", 3)));
        OrderResponse response = handler.handle(first);

        assertEquals(OrderStatus.STOCK_RESERVED, response.getStatus());
        assertEquals(1100L, response.getTotalAmount());
        assertEquals(List.of("sku-a", "sku-b"), catalog.calls.getFirst());
        assertEquals(1, inventory.commands.getFirst().items().getFirst().quantity());
        assertEquals(5, inventory.commands.getFirst().items().get(1).quantity());

        Order stored = repository.findByIdempotencyKey("user-1", "key-1").orElseThrow();
        assertEquals("名称-sku-a", stored.getItems().getFirst().getSkuName());
        assertEquals("addr-1", stored.getAddressId());
        assertEquals("reservation-" + stored.getOrderId(), stored.getReservationId());
        assertEquals(1, transactions.events.size());
        JsonNode envelope = new ObjectMapper().readTree(transactions.events.getFirst().getPayload());
        assertEquals("1.0", envelope.get("specversion").asText());
        assertEquals("novashop.order.order.created.v1", envelope.get("type").asText());
        assertTrue(envelope.get("id").asText().matches("[0-9A-Z]{26}"));
        assertEquals(2, envelope.get("data").get("items").size());

        CreateOrderCommand replay = command("key-1", List.of(item("sku-b", 5), item("sku-a", 1)));
        assertEquals(response.getOrderId(), handler.handle(replay).getOrderId());
        assertEquals(1, catalog.calls.size());
        assertEquals(1, inventory.commands.size());
    }

    @Test
    void sameKeyWithDifferentRequestHasOrd5003AndNoSideEffects() {
        handler.handle(command("key-2", List.of(item("sku-a", 1))));

        assertThrows(IdempotencyConflictException.class,
                () -> handler.handle(command("key-2", List.of(item("sku-a", 2)))));
        assertEquals(1, catalog.calls.size());
        assertEquals(1, inventory.commands.size());
        assertEquals(1, transactions.events.size());
    }

    @Test
    void uniqueKeyRaceRereadsWinnerAndResumesWithoutSecondCatalogCall() {
        CreateOrderCommand command = command("key-race", List.of(item("sku-a", 2)));
        String hash = CreateOrderHandler.requestHash(command, CreateOrderHandler.normalize(command.getItems()));
        transactions.raceWinner = new Order("winning-order", "user-1",
                List.of(new OrderItem("sku-a", "名称-sku-a", 2, 100L)),
                "key-race", hash, "addr-1", "备注", "CNY", NOW, NOW.plusSeconds(1800));

        OrderResponse response = handler.handle(command);

        assertEquals("winning-order", response.getOrderId());
        assertEquals(OrderStatus.STOCK_RESERVED, response.getStatus());
        assertEquals(1, catalog.calls.size());
        assertEquals(1, inventory.commands.size());
        assertEquals("winning-order", inventory.commands.getFirst().orderId());
        assertTrue(transactions.events.isEmpty());
    }

    @Test
    void unknownInventoryResultKeepsCreatedAndReplayUsesStoredSnapshots() {
        inventory.nextFailure = new DownstreamUnavailableException("inventory", null);
        CreateOrderCommand command = command("key-3", List.of(item("sku-a", 2)));

        BusinessException unavailable = assertThrows(BusinessException.class, () -> handler.handle(command));
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, unavailable.getErrorCode());
        Order created = repository.findByIdempotencyKey("user-1", "key-3").orElseThrow();
        assertEquals(OrderStatus.CREATED, created.getStatus());

        OrderResponse recovered = handler.handle(command);
        assertEquals(created.getOrderId(), recovered.getOrderId());
        assertEquals(OrderStatus.STOCK_RESERVED, recovered.getStatus());
        assertEquals(1, catalog.calls.size());
        assertEquals(2, inventory.commands.size());
        assertEquals(created.getOrderId(), inventory.commands.get(1).orderId());
    }

    @Test
    void insufficientStockClosesOrderAndReplayReturnsOriginalConflict() {
        inventory.nextFailure = new StockInsufficientException();
        CreateOrderCommand command = command("key-4", List.of(item("sku-a", 1)));

        BusinessException first = assertThrows(BusinessException.class, () -> handler.handle(command));
        assertEquals(ErrorCode.STOCK_INSUFFICIENT, first.getErrorCode());
        Order closed = repository.findByIdempotencyKey("user-1", "key-4").orElseThrow();
        assertEquals(OrderStatus.CLOSED, closed.getStatus());
        assertEquals("STOCK_INSUFFICIENT", closed.getCloseReason());
        assertEquals(2, transactions.events.size());
        assertEquals(OrderEventFactory.ORDER_CLOSED, transactions.events.get(1).getEventType());

        BusinessException replay = assertThrows(BusinessException.class, () -> handler.handle(command));
        assertEquals(ErrorCode.STOCK_INSUFFICIENT, replay.getErrorCode());
        assertEquals(1, inventory.commands.size());
        assertEquals(2, transactions.events.size());
    }

    @Test
    void insufficientCloseVersionConflictRereadsAlreadyClosedOrder() {
        inventory.nextFailure = new StockInsufficientException();
        transactions.closeConflictState = OrderStatus.CLOSED;

        BusinessException error = assertThrows(BusinessException.class,
                () -> handler.handle(command("key-5", List.of(item("sku-a", 1)))));
        assertEquals(ErrorCode.STOCK_INSUFFICIENT, error.getErrorCode());
        assertEquals(OrderStatus.CLOSED,
                repository.findByIdempotencyKey("user-1", "key-5").orElseThrow().getStatus());
    }

    @Test
    void insufficientCloseVersionConflictRejectsOtherCurrentState() {
        inventory.nextFailure = new StockInsufficientException();
        transactions.closeConflictState = OrderStatus.STOCK_RESERVED;

        BusinessException error = assertThrows(BusinessException.class,
                () -> handler.handle(command("key-6", List.of(item("sku-a", 1)))));
        assertEquals(ErrorCode.ORDER_INVALID_STATE, error.getErrorCode());
        assertEquals(OrderStatus.STOCK_RESERVED,
                repository.findByIdempotencyKey("user-1", "key-6").orElseThrow().getStatus());
    }

    @Test
    void catalogFailureDoesNotPersistAnything() {
        catalog.nextFailure = new DownstreamUnavailableException("catalog", null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> handler.handle(command("key-7", List.of(item("sku-a", 1)))));
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, error.getErrorCode());
        assertTrue(repository.store.isEmpty());
        assertTrue(transactions.events.isEmpty());
        assertTrue(inventory.commands.isEmpty());
    }

    @Test
    void rejectsCouponAndAmountOverflowBeforePersistence() {
        CreateOrderCommand coupon = command("key-8", List.of(item("sku-a", 1)));
        coupon.setCouponId("coupon-1");
        BusinessException unsupported = assertThrows(BusinessException.class, () -> handler.handle(coupon));
        assertEquals(ErrorCode.BAD_REQUEST, unsupported.getErrorCode());

        catalog.prices.put("sku-a", price("sku-a", Long.MAX_VALUE));
        BusinessException overflow = assertThrows(BusinessException.class,
                () -> handler.handle(command("key-9", List.of(item("sku-a", 2)))));
        assertEquals(ErrorCode.BAD_REQUEST, overflow.getErrorCode());
        assertTrue(repository.store.isEmpty());
        assertTrue(inventory.commands.isEmpty());
    }

    @Test
    void detailReturnsRealItemsAndChecksOwnership() {
        OrderResponse created = handler.handle(command("key-10", List.of(item("sku-a", 2))));
        GetOrderHandler query = new GetOrderHandler(repository);

        OrderDetailResponse detail = query.handle("user-1", created.getOrderId());
        assertEquals(NOW, detail.getCreatedAt());
        assertEquals("名称-sku-a", detail.getItems().getFirst().getSkuName());
        assertEquals(200L, detail.getItems().getFirst().getSubtotalAmount());
        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> query.handle("other-user", created.getOrderId()));
        assertEquals(ErrorCode.FORBIDDEN, forbidden.getErrorCode());
    }

    private static CreateOrderCommand command(String key, List<CreateOrderCommand.Item> items) {
        return CreateOrderCommand.builder().userId("user-1").idempotencyKey(key)
                .addressId("addr-1").remark("备注").items(items).build();
    }

    private static CreateOrderCommand.Item item(String skuId, int quantity) {
        return CreateOrderCommand.Item.builder().skuId(skuId).quantity(quantity).build();
    }

    private static CatalogPricingPort.SkuPrice price(String skuId, long amount) {
        return new CatalogPricingPort.SkuPrice(skuId, "product-1", "名称-" + skuId,
                amount, "CNY", "ON_SALE", 1L);
    }

    private static final class FakeCatalog implements CatalogPricingPort {
        private final Map<String, SkuPrice> prices = new HashMap<>();
        private final List<List<String>> calls = new ArrayList<>();
        private RuntimeException nextFailure;

        private FakeCatalog() {
            prices.put("sku-a", price("sku-a", 100L));
            prices.put("sku-b", price("sku-b", 200L));
        }

        @Override
        public List<SkuPrice> getPrices(List<String> skuIds) {
            calls.add(List.copyOf(skuIds));
            if (nextFailure != null) {
                RuntimeException failure = nextFailure;
                nextFailure = null;
                throw failure;
            }
            return skuIds.stream().map(prices::get).filter(java.util.Objects::nonNull).toList();
        }
    }

    private static final class FakeInventory implements InventoryReservationPort {
        private final List<ReserveCommand> commands = new ArrayList<>();
        private RuntimeException nextFailure;

        @Override
        public Reservation reserve(ReserveCommand command) {
            commands.add(command);
            if (nextFailure != null) {
                RuntimeException failure = nextFailure;
                nextFailure = null;
                throw failure;
            }
            return new Reservation("reservation-" + command.orderId(), NOW.plusSeconds(1800));
        }
    }

    private static final class FakeTransactions implements OrderTransactionPort {
        private final FakeOrderRepository repository;
        private final List<OutboxItem> events = new ArrayList<>();
        private OrderStatus closeConflictState;
        private Order raceWinner;

        private FakeTransactions(FakeOrderRepository repository) {
            this.repository = repository;
        }

        @Override
        public Order create(Order order, OutboxItem createdEvent) {
            if (raceWinner != null) {
                repository.save(raceWinner);
                throw new OrderAlreadyExistsException();
            }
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
            if (closeConflictState != null) {
                Order current;
                if (closeConflictState == OrderStatus.CLOSED) {
                    current = FakeOrderRepository.copy(order, order.getVersion() + 1);
                } else {
                    Order stored = repository.findById(order.getOrderId()).orElseThrow();
                    stored.markStockReserved("concurrent-reservation");
                    current = FakeOrderRepository.copy(stored, stored.getVersion() + 1);
                }
                repository.store.put(order.getOrderId(), current);
                throw new OrderVersionConflictException();
            }
            Order saved = repository.save(order);
            events.add(closedEvent);
            return saved;
        }
    }

    private static final class FakeOrderRepository implements OrderRepository {
        private final Map<String, Order> store = new HashMap<>();
        private final Map<String, String> idempotency = new HashMap<>();

        @Override
        public Order save(Order order) {
            Order existing = store.get(order.getOrderId());
            if (existing == null) {
                String key = order.getUserId() + "\0" + order.getIdempotencyKey();
                if (idempotency.containsKey(key)) {
                    throw new OrderAlreadyExistsException();
                }
                idempotency.put(key, order.getOrderId());
                existing = copy(order, 0L);
            } else {
                if (existing.getVersion() != order.getVersion()) {
                    throw new OrderVersionConflictException();
                }
                existing = copy(order, existing.getVersion() + 1);
            }
            store.put(order.getOrderId(), existing);
            return copy(existing, existing.getVersion());
        }

        @Override
        public Optional<Order> findById(String orderId) {
            return Optional.ofNullable(store.get(orderId)).map(order -> copy(order, order.getVersion()));
        }

        @Override
        public Optional<Order> findByIdempotencyKey(String userId, String key) {
            return Optional.ofNullable(idempotency.get(userId + "\0" + key))
                    .flatMap(this::findById);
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
