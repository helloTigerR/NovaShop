package com.novashop.payment.domain.model;

import java.time.Instant;

/** 与支付单写入处于同一事务的 CloudEvents 发件箱条目。 */
public class OutboxItem {

    private Long id;
    private final String eventId;
    private final String aggregateType;
    private final String aggregateId;
    private final String eventType;
    private final String payload;
    private final Instant createdAt;
    private OutboxStatus status;
    private int retryCount;
    private Instant publishedAt;

    public OutboxItem(Long id, String eventId, String aggregateType, String aggregateId,
                      String eventType, String payload, Instant createdAt) {
        this(id, eventId, aggregateType, aggregateId, eventType, payload, createdAt,
                OutboxStatus.PENDING, 0, null);
    }

    public OutboxItem(Long id, String eventId, String aggregateType, String aggregateId,
                      String eventType, String payload, Instant createdAt,
                      OutboxStatus status, int retryCount, Instant publishedAt) {
        this.id = id;
        this.eventId = eventId;
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.payload = payload;
        this.createdAt = createdAt;
        this.status = status;
        this.retryCount = retryCount;
        this.publishedAt = publishedAt;
    }

    public void assignId(long id) {
        if (this.id != null && this.id != id) {
            throw new IllegalStateException("Outbox ID 已分配");
        }
        this.id = id;
    }

    public void markPublished(Instant publishedAt) {
        this.status = OutboxStatus.PUBLISHED;
        this.publishedAt = publishedAt;
    }

    public void markFailed() {
        this.status = OutboxStatus.FAILED;
        this.retryCount++;
    }

    public Long getId() { return id; }
    public String getEventId() { return eventId; }
    public String getAggregateType() { return aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public String getEventType() { return eventType; }
    public String getPayload() { return payload; }
    public Instant getCreatedAt() { return createdAt; }
    public OutboxStatus getStatus() { return status; }
    public int getRetryCount() { return retryCount; }
    public Instant getPublishedAt() { return publishedAt; }
}
