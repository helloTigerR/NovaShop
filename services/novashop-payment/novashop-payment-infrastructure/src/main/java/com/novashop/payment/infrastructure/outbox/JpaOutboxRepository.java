package com.novashop.payment.infrastructure.outbox;

import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.OutboxStatus;
import com.novashop.payment.domain.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

@Repository
@Profile("docker")
@RequiredArgsConstructor
public class JpaOutboxRepository implements OutboxRepository {

    private final OutboxEventJpaRepository outboxJpa;

    @Override
    public OutboxItem save(OutboxItem item) {
        return toDomain(outboxJpa.save(toEntity(item)));
    }

    @Override
    public List<OutboxItem> findPending(int limit) {
        return outboxJpa.findPending(PageRequest.of(0, limit)).stream()
                .map(JpaOutboxRepository::toDomain).collect(Collectors.toList());
    }

    @Override
    public void markPublished(Long id, Instant publishedAt) {
        outboxJpa.markPublished(id, publishedAt);
    }

    @Override
    public void markFailed(Long id) {
        outboxJpa.markFailed(id);
    }

    private static OutboxEventJpaEntity toEntity(OutboxItem item) {
        OutboxEventJpaEntity entity = new OutboxEventJpaEntity();
        entity.setId(item.getId());
        entity.setEventId(item.getEventId());
        entity.setAggregateType(item.getAggregateType());
        entity.setAggregateId(item.getAggregateId());
        entity.setEventType(item.getEventType());
        entity.setPayload(item.getPayload());
        entity.setStatus(item.getStatus().name());
        entity.setRetryCount(item.getRetryCount());
        entity.setCreatedAt(item.getCreatedAt());
        entity.setPublishedAt(item.getPublishedAt());
        return entity;
    }

    private static OutboxItem toDomain(OutboxEventJpaEntity entity) {
        return new OutboxItem(entity.getId(), entity.getEventId(), entity.getAggregateType(),
                entity.getAggregateId(), entity.getEventType(), entity.getPayload(),
                entity.getCreatedAt(), OutboxStatus.valueOf(entity.getStatus()),
                entity.getRetryCount(), entity.getPublishedAt());
    }
}
