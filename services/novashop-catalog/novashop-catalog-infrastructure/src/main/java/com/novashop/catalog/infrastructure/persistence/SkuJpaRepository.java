package com.novashop.catalog.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** Spring Data JPA：SKU。 */
public interface SkuJpaRepository extends JpaRepository<SkuJpaEntity, String> {

    List<SkuJpaEntity> findByProductId(String productId);

    List<SkuJpaEntity> findByProductIdIn(List<String> productIds);

    /**
     * 删除某商品全部 SKU。
     * <p>
     * 必须 clearAutomatically：聚合读取时已把旧 SKU 加载进持久化上下文，
     * JPQL DELETE 只改数据库不同步上下文；若不清空，随后插入同 skuId 的新实体会与
     * 残留的托管实体冲突，抛 ObjectOptimisticLockingFailureException。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM SkuJpaEntity s WHERE s.productId = :productId")
    void deleteByProductId(@Param("productId") String productId);
}
