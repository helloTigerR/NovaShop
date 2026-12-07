package com.novashop.catalog.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Map;

/** skus 表映射。 */
@Getter
@Setter
@Entity
@Table(name = "skus")
public class SkuJpaEntity {

    @Id
    @Column(name = "sku_id", length = 48)
    private String skuId;

    @Column(name = "product_id", nullable = false, length = 32)
    private String productId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attributes", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> attributes;

    @Column(name = "price_amount", nullable = false)
    private long priceAmount;

    @Column(name = "status", nullable = false, length = 16)
    private String status;
}
