package com.novashop.notification.domain.repository;

import com.novashop.notification.domain.model.Notification;

import java.util.Optional;

/** 通知仓储接口（领域层定义，基础设施层实现）。 */
public interface NotificationRepository {

    Notification save(Notification notification);

    Optional<Notification> findById(String notificationId);
}
