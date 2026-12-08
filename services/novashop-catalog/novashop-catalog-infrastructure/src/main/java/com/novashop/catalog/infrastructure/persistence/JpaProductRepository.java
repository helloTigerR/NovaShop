package com.novashop.catalog.infrastructure.persistence;

import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;
import com.novashop.catalog.domain.repository.ProductRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 商品仓储 JPA 实现（docker/prod）。
 * 聚合组装：products 主表 + skus 子表 → Product 聚合；列表查询批量取 SKU 避免 N+1。
 */
@Repository
@Profile("docker")
@RequiredArgsConstructor
public class JpaProductRepository implements ProductRepository {

    private final ProductJpaRepository productJpa;
    private final SkuJpaRepository skuJpa;

    @Override
    public Product save(Product product) {
        // 顺序：先清 SKU（JPQL DELETE 立即执行并清空上下文）→ 存主表 → 插新 SKU。
        // 避免 Hibernate ActionQueue 将 INSERT 排在 DELETE 之前导致主键冲突。
        skuJpa.deleteByProductId(product.getProductId());
        productJpa.save(toEntity(product));
        skuJpa.saveAll(product.getSkus().stream()
                .map(s -> toSkuEntity(product.getProductId(), s))
                .collect(Collectors.toList()));
        return product;
    }

    @Override
    public Optional<Product> findById(String productId) {
        return productJpa.findById(productId)
                .filter(e -> e.getDeletedAt() == null)
                .map(this::toDomainWithSkus);
    }

    @Override
    public List<Product> findBySkuIds(Collection<String> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return List.of();
        }
        return assembleWithSkus(productJpa.findBySkuIds(skuIds));
    }

    @Override
    public List<Product> search(String categoryId, String status, String keyword, int page, int size) {
        List<ProductJpaEntity> rows = productJpa.findAll(buildSpec(categoryId, status, keyword),
                PageRequest.of(Math.max(page - 1, 0), size, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent();
        return assembleWithSkus(rows);
    }

    @Override
    public long count(String categoryId, String status, String keyword) {
        return productJpa.count(buildSpec(categoryId, status, keyword));
    }

    private Specification<ProductJpaEntity> buildSpec(String categoryId, String status, String keyword) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isNull(root.get("deletedAt")));
            if (categoryId != null && !categoryId.isBlank()) {
                predicates.add(cb.equal(root.get("categoryId"), categoryId));
            }
            if (status != null && !status.isBlank()) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (keyword != null && !keyword.isBlank()) {
                predicates.add(cb.like(root.get("title"), "%" + keyword + "%"));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private List<Product> assembleWithSkus(List<ProductJpaEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<String, List<SkuJpaEntity>> skuGroups = skuJpa.findByProductIdIn(
                        rows.stream().map(ProductJpaEntity::getProductId).collect(Collectors.toList()))
                .stream().collect(Collectors.groupingBy(SkuJpaEntity::getProductId));
        return rows.stream()
                .map(e -> toDomain(e, skuGroups.getOrDefault(e.getProductId(), List.of())))
                .collect(Collectors.toList());
    }

    private Product toDomainWithSkus(ProductJpaEntity e) {
        return toDomain(e, skuJpa.findByProductId(e.getProductId()));
    }

    private static ProductJpaEntity toEntity(Product p) {
        ProductJpaEntity e = new ProductJpaEntity();
        e.setProductId(p.getProductId());
        e.setTitle(p.getTitle());
        e.setCategoryId(p.getCategoryId());
        e.setStatus(p.getStatus().name());
        e.setDescription(p.getDescription());
        e.setCoverUrls(p.getCoverUrls());
        e.setSalesCount(p.getSalesCount());
        e.setVersion(p.getVersion());
        e.setCreatedAt(p.getCreatedAt());
        e.setUpdatedAt(p.getUpdatedAt());
        e.setDeletedAt(p.getDeletedAt());
        return e;
    }

    private static SkuJpaEntity toSkuEntity(String productId, Sku s) {
        SkuJpaEntity e = new SkuJpaEntity();
        e.setSkuId(s.getSkuId());
        e.setProductId(productId);
        e.setAttributes(s.getAttributes());
        e.setPriceAmount(s.getPriceAmount());
        e.setStatus(s.getStatus().name());
        return e;
    }

    private static Product toDomain(ProductJpaEntity e, List<SkuJpaEntity> skus) {
        return Product.reconstitute(e.getProductId(), e.getTitle(), e.getCategoryId(),
                ProductStatus.valueOf(e.getStatus()), e.getDescription(), e.getCoverUrls(),
                skus.stream().map(JpaProductRepository::toSkuDomain).collect(Collectors.toList()),
                e.getSalesCount(), e.getVersion(), e.getCreatedAt(), e.getUpdatedAt(), e.getDeletedAt());
    }

    private static Sku toSkuDomain(SkuJpaEntity e) {
        return new Sku(e.getSkuId(), e.getAttributes(), e.getPriceAmount(), ProductStatus.valueOf(e.getStatus()));
    }
}
