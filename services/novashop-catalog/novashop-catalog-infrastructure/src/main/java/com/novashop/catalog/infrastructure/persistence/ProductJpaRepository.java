package com.novashop.catalog.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Spring Data JPA：商品。列表过滤用 Specification 动态拼装。 */
public interface ProductJpaRepository extends JpaRepository<ProductJpaEntity, String>,
        JpaSpecificationExecutor<ProductJpaEntity> {
}
