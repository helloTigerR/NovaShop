package com.novashop.inventory.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "stocks")
public class StockJpaEntity {

    @Id
    @Column(name = "sku_id", length = 48)
    private String skuId;

    @Column(name = "available", nullable = false)
    private int availableQuantity;

    @Column(name = "reserved", nullable = false)
    private int reservedQuantity;
}
