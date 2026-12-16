package com.novashop.inventory.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockJpaRepository extends JpaRepository<StockJpaEntity, String> {

    @Modifying
    @Query("""
            UPDATE StockJpaEntity s
               SET s.availableQuantity = s.availableQuantity - :quantity,
                   s.reservedQuantity = s.reservedQuantity + :quantity
             WHERE s.skuId = :skuId AND s.availableQuantity >= :quantity
            """)
    int reserve(@Param("skuId") String skuId, @Param("quantity") int quantity);

    @Modifying
    @Query("""
            UPDATE StockJpaEntity s
               SET s.reservedQuantity = s.reservedQuantity - :quantity
             WHERE s.skuId = :skuId AND s.reservedQuantity >= :quantity
            """)
    int deduct(@Param("skuId") String skuId, @Param("quantity") int quantity);
}
