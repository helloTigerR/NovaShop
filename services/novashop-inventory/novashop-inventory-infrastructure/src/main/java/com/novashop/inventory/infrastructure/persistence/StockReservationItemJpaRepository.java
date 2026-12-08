package com.novashop.inventory.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockReservationItemJpaRepository
        extends JpaRepository<StockReservationItemJpaEntity, StockReservationItemId> {
    List<StockReservationItemJpaEntity> findByReservationIdOrderBySkuId(String reservationId);
}
