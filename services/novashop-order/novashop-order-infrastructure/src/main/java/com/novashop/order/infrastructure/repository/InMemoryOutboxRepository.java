package com.novashop.order.infrastructure.repository;

import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OutboxRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * 发件箱仓储内存实现（骨架阶段）。
 * 完整实现应基于 JPA，与订单同库同事务写入。
 */
@Repository
public class InMemoryOutboxRepository implements OutboxRepository {

    private final Map<Long, OutboxItem> store = new ConcurrentHashMap<>();
    private final AtomicLong idGen = new AtomicLong(1);

    @Override
    public OutboxItem save(OutboxItem item) {
        // 骨架：内存实现自行分配 ID；JPA 实现由数据库生成
        store.put(item.getId() != null ? item.getId() : idGen.getAndIncrement(), item);
        return item;
    }

    @Override
    public List<OutboxItem> findPending(int limit) {
        return store.values().stream()
                .filter(i -> i.getStatus() == com.novashop.order.domain.model.OutboxStatus.PENDING)
                .limit(limit)
                .collect(Collectors.toList());
    }

    @Override
    public void markPublished(Long id) {
        OutboxItem item = store.get(id);
        if (item != null) {
            item.markPublished(java.time.Instant.now());
        }
    }

    @Override
    public void markFailed(Long id) {
        OutboxItem item = store.get(id);
        if (item != null) {
            item.markFailed();
        }
    }
}
