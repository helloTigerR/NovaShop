package com.novashop.payment.domain.repository;

import com.novashop.payment.domain.model.OutboxItem;

import java.time.Instant;
import java.util.List;

/** 发件箱仓储接口。 */
public interface OutboxRepository {

    OutboxItem save(OutboxItem item);

    List<OutboxItem> findPending(int limit);

    void markPublished(Long id, Instant publishedAt);

    void markFailed(Long id);
}
