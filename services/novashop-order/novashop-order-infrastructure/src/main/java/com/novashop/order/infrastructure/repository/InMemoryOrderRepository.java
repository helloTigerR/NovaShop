package com.novashop.order.infrastructure.repository;

import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.repository.OrderAlreadyExistsException;
import com.novashop.order.domain.repository.OrderRepository;
import com.novashop.order.domain.repository.OrderVersionConflictException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** local 内存仓储：唯一幂等键、乐观锁和快照复制语义与 JPA 对齐。 */
@Repository
@Profile("local")
public class InMemoryOrderRepository implements OrderRepository {

    private final Map<String, Order> store = new HashMap<>();
    private final Map<String, String> idempotencyIndex = new HashMap<>();

    @Override
    public synchronized Order save(Order order) {
        Order persisted = store.get(order.getOrderId());
        if (persisted == null) {
            String key = idempotencyKey(order.getUserId(), order.getIdempotencyKey());
            if (idempotencyIndex.containsKey(key)) {
                throw new OrderAlreadyExistsException();
            }
            persisted = copy(order, 0L);
            store.put(order.getOrderId(), persisted);
            idempotencyIndex.put(key, order.getOrderId());
            return copy(persisted);
        }
        if (persisted.getVersion() != order.getVersion()) {
            throw new OrderVersionConflictException();
        }
        persisted = copy(order, persisted.getVersion() + 1);
        store.put(order.getOrderId(), persisted);
        return copy(persisted);
    }

    @Override
    public synchronized Optional<Order> findById(String orderId) {
        return Optional.ofNullable(store.get(orderId)).map(InMemoryOrderRepository::copy);
    }

    @Override
    public synchronized Optional<Order> findByIdempotencyKey(String userId, String idempotencyKey) {
        String orderId = idempotencyIndex.get(idempotencyKey(userId, idempotencyKey));
        return orderId == null ? Optional.empty() : findById(orderId);
    }

    private static String idempotencyKey(String userId, String key) {
        return userId + "\0" + key;
    }

    private static Order copy(Order order) {
        return copy(order, order.getVersion());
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
