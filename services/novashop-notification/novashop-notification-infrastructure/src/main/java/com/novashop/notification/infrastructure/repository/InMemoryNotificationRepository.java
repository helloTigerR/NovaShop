package com.novashop.notification.infrastructure.repository;

import com.novashop.notification.domain.model.Notification;
import com.novashop.notification.domain.repository.NotificationRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 通知仓储内存实现（骨架阶段）。 */
@Repository
public class InMemoryNotificationRepository implements NotificationRepository {

    private final Map<String, Notification> store = new ConcurrentHashMap<>();

    @Override
    public Notification save(Notification notification) {
        store.put(notification.getNotificationId(), notification);
        return notification;
    }

    @Override
    public Optional<Notification> findById(String notificationId) {
        return Optional.ofNullable(store.get(notificationId));
    }
}
