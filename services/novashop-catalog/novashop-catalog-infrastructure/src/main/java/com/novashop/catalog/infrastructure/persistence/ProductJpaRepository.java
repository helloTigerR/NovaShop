package com.novashop.catalog.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/** Spring Data JPA：商品。列表过滤用 Specification 动态拼装。 */
public interface ProductJpaRepository extends JpaRepository<ProductJpaEntity, String>,
        JpaSpecificationExecutor<ProductJpaEntity> {

    @Query("SELECT p FROM ProductJpaEntity p WHERE p.deletedAt IS NULL "
            + "AND p.productId IN (SELECT s.productId FROM SkuJpaEntity s WHERE s.skuId IN :skuIds)")
    List<ProductJpaEntity> findBySkuIds(@Param("skuIds") Collection<String> skuIds);
}
