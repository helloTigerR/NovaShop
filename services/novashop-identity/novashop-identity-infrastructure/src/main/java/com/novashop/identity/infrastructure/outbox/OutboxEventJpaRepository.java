package com.novashop.identity.infrastructure.outbox;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

/** Outbox 仓储。 */
public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventJpaEntity, Long> {

    /** 待投递事件：NEW，或 FAILED 且未超过重试上限（至少一次语义）。 */
    @Query("SELECT e FROM OutboxEventJpaEntity e " +
            "WHERE e.status = 'NEW' OR (e.status = 'FAILED' AND e.retryCount < 5) " +
            "ORDER BY e.id ASC")
    List<OutboxEventJpaEntity> findPending(Pageable pageable);

    /** 仅当未发布时置为 PUBLISHED，避免多实例重复推进状态。 */
    @Modifying
    @Query("UPDATE OutboxEventJpaEntity e SET e.status = 'PUBLISHED', e.publishedAt = :at " +
            "WHERE e.id = :id AND e.status <> 'PUBLISHED'")
    int markPublished(@Param("id") Long id, @Param("at") Instant at);

    @Modifying
    @Query("UPDATE OutboxEventJpaEntity e SET e.retryCount = e.retryCount + 1, e.status = 'FAILED' " +
            "WHERE e.id = :id")
    int markFailed(@Param("id") Long id);
}
