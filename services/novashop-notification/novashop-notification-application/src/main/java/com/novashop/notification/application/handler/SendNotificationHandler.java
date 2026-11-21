package com.novashop.notification.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.notification.api.dto.NotificationView;
import com.novashop.notification.application.command.SendNotificationCommand;
import com.novashop.notification.domain.model.Notification;
import com.novashop.notification.domain.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 发送通知命令处理器。
 * 完整流程：落库 → 调邮件/短信/站内信渠道 → 更新状态；幂等由事件 inbox 保证（docs/05 §5）。
 * 骨架直接标记 SENT。
 */
@Component
@RequiredArgsConstructor
public class SendNotificationHandler {

    private final NotificationRepository notificationRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public NotificationView handle(SendNotificationCommand cmd) {
        String id = idGenerator.nextIdString();
        Notification n = new Notification(id, cmd.getUserId(), cmd.getType(), cmd.getContent(), clock.now());
        n.markSent();
        notificationRepository.save(n);
        return NotificationView.builder()
                .notificationId(n.getNotificationId())
                .userId(n.getUserId())
                .type(n.getType())
                .content(n.getContent())
                .status(n.getStatus().name())
                .createdAt(n.getCreatedAt())
                .build();
    }
}
