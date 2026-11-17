package com.novashop.order.infrastructure.repository;

import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.repository.OrderRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 订单仓储内存实现（骨架阶段）。
 * 完整实现应基于 JPA/MyBatis，见 docs/06 §3。
 */
@Repository
public class InMemoryOrderRepository implements OrderRepository {

    private final Map<String, Order> store = new ConcurrentHashMap<>();
    private final Map<String, String> idempotencyIndex = new ConcurrentHashMap<>(); // key=userId:idempotencyKey -> orderId

    @Override
    public Order save(Order order) {
        store.put(order.getOrderId(), order);
        return order;
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return Optional.ofNullable(store.get(orderId));
    }

    @Override
    public Optional<Order> findByIdempotencyKey(String userId, String idempotencyKey) {
        String key = userId + ":" + idempotencyKey;
        String orderId = idempotencyIndex.get(key);
        if (orderId == null) {
            // 骨架阶段：首次写入幂等索引（实际应在事务内原子写入）
            return Optional.empty();
        }
        return findById(orderId);
    }
}
