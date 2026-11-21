package com.novashop.catalog.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

/**
 * 商品（SPU）聚合根。
 * <p>
 * DDD 规则：上下架状态变更通过领域方法，禁止直接 setStatus；
 * 版本号用于 CDC 同步与乐观锁（docs/06 §4）。
 */
@Getter
public class Product {

    private final String productId;
    private String title;
    private final String categoryId;
    private ProductStatus status;
    private String description;
    private final List<Sku> skus;
    private long version;
    private final Instant createdAt;
    private Instant updatedAt;

    public Product(String productId, String title, String categoryId, String description,
                   List<Sku> skus, Instant createdAt) {
        this.productId = productId;
        this.title = title;
        this.categoryId = categoryId;
        this.description = description;
        this.skus = List.copyOf(skus);
        this.status = ProductStatus.DRAFT;
        this.version = 1;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public long getMinPriceAmount() {
        return skus.stream().mapToLong(Sku::getPriceAmount).min().orElse(0L);
    }

    public void publish(Instant now) {
        if (this.status != ProductStatus.DRAFT && this.status != ProductStatus.OFF_SALE) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "当前状态不允许上架");
        }
        this.status = ProductStatus.ON_SALE;
        this.updatedAt = now;
        this.version++;
    }
}
