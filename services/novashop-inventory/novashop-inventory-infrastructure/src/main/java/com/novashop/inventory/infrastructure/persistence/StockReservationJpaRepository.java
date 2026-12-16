package com.novashop.inventory.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StockReservationJpaRepository extends JpaRepository<StockReservationJpaEntity, String> {
    Optional<StockReservationJpaEntity> findByOrderId(String orderId);

    @Modifying
    @Query("""
            UPDATE StockReservationJpaEntity r
               SET r.status = 'DEDUCTED'
             WHERE r.reservationId = :reservationId AND r.status = 'RESERVED'
            """)
    int markDeducted(@Param("reservationId") String reservationId);
}
