package com.novashop.order.domain.model;

import java.time.Instant;

/**
 * 发件箱条目（Outbox Pattern）。
 * <p>
 * 与业务数据同库同事务写入，由独立 Publisher 轮询并投递到 Kafka，
 * 保证"业务变更"与"事件发布"的最终一致性（docs/05 §5.3）。
 * <p>
 * 事件 schema 对应 contracts/events/schemas/。
 */
public class OutboxItem {

    private final Long id;
    private final String aggregateType;   // "order"
    private final String aggregateId;     // orderId
    private final String eventType;       // "novashop.order.order.created.v1"
    private final String payload;         // JSON
    private final Instant createdAt;
    private OutboxStatus status;
    private Instant publishedAt;

    public OutboxItem(Long id, String aggregateType, String aggregateId,
                      String eventType, String payload, Instant createdAt) {
        this.id = id;
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.payload = payload;
        this.createdAt = createdAt;
        this.status = OutboxStatus.PENDING;
    }

    public void markPublished(Instant publishedAt) {
        this.status = OutboxStatus.PUBLISHED;
        this.publishedAt = publishedAt;
    }

    public void markFailed() {
        this.status = OutboxStatus.FAILED;
    }

    // getters
    public Long getId() { return id; }
    public String getAggregateType() { return aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public String getEventType() { return eventType; }
    public String getPayload() { return payload; }
    public Instant getCreatedAt() { return createdAt; }
    public OutboxStatus getStatus() { return status; }
    public Instant getPublishedAt() { return publishedAt; }
}
