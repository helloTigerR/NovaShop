package com.novashop.order.infrastructure.repository;

import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderItem;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.repository.OrderAlreadyExistsException;
import com.novashop.order.domain.repository.OrderVersionConflictException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InMemoryOrderRepositoryTest {

    @Test
    void enforcesUniqueIdempotencyAndOptimisticVersion() {
        InMemoryOrderRepository repository = new InMemoryOrderRepository();
        Order first = repository.save(order("order-1", "key-1"));
        assertEquals(0L, first.getVersion());

        assertThrows(OrderAlreadyExistsException.class,
                () -> repository.save(order("order-2", "key-1")));

        first.markStockReserved("reservation-1");
        Order reserved = repository.save(first);
        assertEquals(1L, reserved.getVersion());
        assertEquals(OrderStatus.STOCK_RESERVED, repository.findById("order-1").orElseThrow().getStatus());

        Order stale = repository.findById("order-1").orElseThrow();
        Order concurrentlyClosed = repository.findById("order-1").orElseThrow();
        concurrentlyClosed.close("USER_CANCEL");
        repository.save(concurrentlyClosed);
        stale.close("STOCK_INSUFFICIENT");
        assertThrows(OrderVersionConflictException.class, () -> repository.save(stale));
    }

    private static Order order(String orderId, String key) {
        Instant now = Instant.parse("2026-12-09T00:00:00Z");
        return new Order(orderId, "user-1", List.of(new OrderItem("sku-1", "名称", 1, 100L)),
                key, "hash", "address", null, "CNY", now, now.plusSeconds(1800));
    }
}
