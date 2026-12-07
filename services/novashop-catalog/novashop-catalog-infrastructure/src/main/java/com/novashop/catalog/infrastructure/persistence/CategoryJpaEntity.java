package com.novashop.catalog.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** categories 表映射。 */
@Getter
@Setter
@Entity
@Table(name = "categories")
public class CategoryJpaEntity {

    @Id
    @Column(name = "category_id", length = 32)
    private String categoryId;

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    @Column(name = "parent_id", length = 32)
    private String parentId;

    @Column(name = "sort", nullable = false)
    private int sort;
}
