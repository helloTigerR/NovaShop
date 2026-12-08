package com.novashop.inventory.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StockReservationJpaRepository extends JpaRepository<StockReservationJpaEntity, String> {
    Optional<StockReservationJpaEntity> findByOrderId(String orderId);
}
