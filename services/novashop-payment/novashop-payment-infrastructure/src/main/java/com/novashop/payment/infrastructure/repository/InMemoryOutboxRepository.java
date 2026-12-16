package com.novashop.payment.infrastructure.repository;

import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.OutboxStatus;
import com.novashop.payment.domain.repository.OutboxRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/** local 发件箱；PENDING 与可重试 FAILED 均会被查询。 */
@Repository
@Profile("local")
public class InMemoryOutboxRepository implements OutboxRepository {

    private final Map<Long, OutboxItem> store = new ConcurrentHashMap<>();
    private final AtomicLong idGenerator = new AtomicLong(1L);

    @Override
    public OutboxItem save(OutboxItem item) {
        if (item.getId() == null) {
            item.assignId(idGenerator.getAndIncrement());
        }
        store.put(item.getId(), item);
        return item;
    }

    @Override
    public List<OutboxItem> findPending(int limit) {
        return store.values().stream()
                .filter(item -> item.getStatus() == OutboxStatus.PENDING
                        || (item.getStatus() == OutboxStatus.FAILED && item.getRetryCount() < 5))
                .sorted(Comparator.comparing(OutboxItem::getId))
                .limit(limit)
                .collect(Collectors.toList());
    }

    @Override
    public void markPublished(Long id, Instant publishedAt) {
        OutboxItem item = store.get(id);
        if (item != null) {
            item.markPublished(publishedAt);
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
