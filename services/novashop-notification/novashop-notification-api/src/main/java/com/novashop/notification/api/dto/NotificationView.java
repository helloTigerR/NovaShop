package com.novashop.notification.api.dto;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/** 通知视图（内部接口返回）。 */
@Data
@Builder
public class NotificationView {
    private String notificationId;
    private String userId;
    private String type;
    private String content;
    private String status;
    private Instant createdAt;
}
