package com.novashop.order.domain.repository;

import com.novashop.order.domain.model.OutboxItem;

import java.util.List;

/**
 * 发件箱仓储接口（领域层定义，基础设施层实现）。
 * Publisher 轮询 PENDING 条目并投递。
 */
public interface OutboxRepository {

    OutboxItem save(OutboxItem item);

    List<OutboxItem> findPending(int limit);

    void markPublished(Long id);

    void markFailed(Long id);
}
