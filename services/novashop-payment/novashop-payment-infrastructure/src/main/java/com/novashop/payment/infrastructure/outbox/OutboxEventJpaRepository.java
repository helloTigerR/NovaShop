package com.novashop.payment.infrastructure.outbox;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventJpaEntity, Long> {

    @Query("SELECT e FROM OutboxEventJpaEntity e WHERE e.status = 'PENDING' "
            + "OR (e.status = 'FAILED' AND e.retryCount < 5) ORDER BY e.id ASC")
    List<OutboxEventJpaEntity> findPending(Pageable pageable);

    @Modifying
    @Query("UPDATE OutboxEventJpaEntity e SET e.status = 'PUBLISHED', e.publishedAt = :at "
            + "WHERE e.id = :id AND e.status <> 'PUBLISHED'")
    int markPublished(@Param("id") Long id, @Param("at") Instant at);

    @Modifying
    @Query("UPDATE OutboxEventJpaEntity e SET e.retryCount = e.retryCount + 1, "
            + "e.status = 'FAILED' WHERE e.id = :id AND e.status <> 'PUBLISHED'")
    int markFailed(@Param("id") Long id);
}
