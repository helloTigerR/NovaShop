package com.novashop.notification.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.notification.api.dto.NotificationView;
import com.novashop.notification.application.command.SendNotificationCommand;
import com.novashop.notification.application.handler.SendNotificationHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 通知内部 REST 控制器（骨架验证用）。
 * 生产环境 notification 仅消费 Kafka 事件，无对外 REST（docs/05 §1.2）。
 */
@RestController
@RequestMapping("/internal/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final SendNotificationHandler sendNotificationHandler;

    @PostMapping
    public ApiResponse<NotificationView> send(@RequestBody SendNotificationCommand cmd) {
        return ApiResponse.ok(sendNotificationHandler.handle(cmd));
    }
}
