package com.novashop.notification.domain.model;

import lombok.Getter;

import java.time.Instant;

/**
 * 通知聚合根。
 * notification 为事件消费服务（docs/05 §1.2），消费多域事件后生成通知并投递。
 */
@Getter
public class Notification {

    private final String notificationId;
    private final String userId;
    private final String type;
    private final String content;
    private NotificationStatus status;
    private final Instant createdAt;

    public Notification(String notificationId, String userId, String type, String content, Instant createdAt) {
        this.notificationId = notificationId;
        this.userId = userId;
        this.type = type;
        this.content = content;
        this.status = NotificationStatus.PENDING;
        this.createdAt = createdAt;
    }

    public void markSent() {
        this.status = NotificationStatus.SENT;
    }

    public void markFailed() {
        this.status = NotificationStatus.FAILED;
    }
}
