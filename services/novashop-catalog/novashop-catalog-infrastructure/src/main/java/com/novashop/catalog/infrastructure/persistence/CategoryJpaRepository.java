package com.novashop.catalog.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Spring Data JPA：类目。 */
public interface CategoryJpaRepository extends JpaRepository<CategoryJpaEntity, String> {

    List<CategoryJpaEntity> findAllByOrderBySortAsc();
}
