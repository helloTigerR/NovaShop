package com.novashop.inventory.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "stock_reservation_items")
@IdClass(StockReservationItemId.class)
public class StockReservationItemJpaEntity {

    @Id
    @Column(name = "reservation_id", length = 32)
    private String reservationId;

    @Id
    @Column(name = "sku_id", length = 48)
    private String skuId;

    @Column(name = "quantity", nullable = false)
    private int quantity;
}
