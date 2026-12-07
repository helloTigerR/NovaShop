package com.novashop.catalog.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;

/** products 表映射。 */
@Getter
@Setter
@Entity
@Table(name = "products")
public class ProductJpaEntity {

    @Id
    @Column(name = "product_id", length = 32)
    private String productId;

    @Column(name = "title", nullable = false, length = 256)
    private String title;

    @Column(name = "category_id", nullable = false, length = 32)
    private String categoryId;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "cover_urls", nullable = false, columnDefinition = "jsonb")
    private List<String> coverUrls;

    @Column(name = "sales_count", nullable = false)
    private int salesCount;

    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
