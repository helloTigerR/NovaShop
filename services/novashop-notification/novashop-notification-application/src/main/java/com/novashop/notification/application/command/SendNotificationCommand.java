package com.novashop.notification.application.command;

import lombok.Builder;
import lombok.Data;

/** 发送通知命令（应用层输入；由事件消费者触发）。 */
@Data
@Builder
public class SendNotificationCommand {
    private String userId;
    private String type;
    private String content;
}
