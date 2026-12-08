package com.novashop.order.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OrderJpaRepository extends JpaRepository<OrderJpaEntity, String> {

    Optional<OrderJpaEntity> findByUserIdAndIdempotencyKey(String userId, String idempotencyKey);
}
