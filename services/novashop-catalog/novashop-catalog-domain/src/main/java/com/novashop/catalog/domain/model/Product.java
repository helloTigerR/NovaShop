package com.novashop.catalog.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

/**
 * 商品（SPU）聚合根。
 * <p>
 * DDD 规则：状态与字段变更一律通过领域方法，禁止外部直接 set。
 * version 同时承担乐观锁与 search 索引幂等/乱序丢弃依据（docs/06 §4），
 * 任何可见变更都必须递增版本，否则下游索引会与主库不一致。
 */
@Getter
public class Product {

    private final String productId;
    private String title;
    private String categoryId;
    private ProductStatus status;
    private String description;
    private List<String> coverUrls;
    private List<Sku> skus;
    private int salesCount;
    private long version;
    private final Instant createdAt;
    private Instant updatedAt;
    private Instant deletedAt;

    /** 新建商品：DRAFT，version=1。 */
    public Product(String productId, String title, String categoryId, String description,
                   List<Sku> skus, Instant createdAt) {
        this(productId, title, categoryId, description, null, skus, createdAt);
    }

    public Product(String productId, String title, String categoryId, String description,
                   List<String> coverUrls, List<Sku> skus, Instant createdAt) {
        this.productId = productId;
        this.title = title;
        this.categoryId = categoryId;
        this.description = description;
        this.coverUrls = coverUrls == null ? List.of() : List.copyOf(coverUrls);
        this.skus = List.copyOf(skus);
        this.status = ProductStatus.DRAFT;
        this.salesCount = 0;
        this.version = 1;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    /** 新建并直接上架（运营后台创建即可售）：ON_SALE，version=1。 */
    public static Product createOnSale(String productId, String title, String categoryId, String description,
                                       List<String> coverUrls, List<Sku> skus, Instant createdAt) {
        Product p = new Product(productId, title, categoryId, description, coverUrls, skus, createdAt);
        p.status = ProductStatus.ON_SALE;
        return p;
    }

    /** 从持久化记录还原聚合。 */
    public static Product reconstitute(String productId, String title, String categoryId, ProductStatus status,
                                       String description, List<String> coverUrls, List<Sku> skus,
                                       int salesCount, long version, Instant createdAt,
                                       Instant updatedAt, Instant deletedAt) {
        Product p = new Product(productId, title, categoryId, description, coverUrls, skus, createdAt);
        p.status = status;
        p.salesCount = salesCount;
        p.version = version;
        p.updatedAt = updatedAt;
        p.deletedAt = deletedAt;
        return p;
    }

    public long getMinPriceAmount() {
        return skus.stream().mapToLong(Sku::getPriceAmount).min().orElse(0L);
    }

    public String getCoverUrl() {
        return coverUrls.isEmpty() ? null : coverUrls.get(0);
    }

    public boolean isDeleted() {
        return this.status == ProductStatus.DELETED;
    }

    /** 全量更新（运营后台）。乐观锁校验失败抛 COM-1004。 */
    public void update(String title, String categoryId, String description, List<String> coverUrls,
                       List<Sku> skus, long expectedVersion, Instant now) {
        if (isDeleted()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "商品不存在或已删除");
        }
        if (this.version != expectedVersion) {
            throw new BusinessException(ErrorCode.PRECONDITION_FAILED, "商品已被他人修改，请刷新后重试");
        }
        this.title = title;
        this.categoryId = categoryId;
        this.description = description;
        this.coverUrls = coverUrls == null ? List.of() : List.copyOf(coverUrls);
        this.skus = List.copyOf(skus);
        touch(now);
    }

    public void publish(Instant now) {
        if (this.status != ProductStatus.DRAFT && this.status != ProductStatus.OFF_SALE) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, "当前状态不允许上架");
        }
        this.status = ProductStatus.ON_SALE;
        touch(now);
    }

    /** 下架并软删除。 */
    public void delete(Instant now) {
        if (isDeleted()) {
            return;
        }
        this.status = ProductStatus.DELETED;
        this.deletedAt = now;
        touch(now);
    }

    private void touch(Instant now) {
        this.updatedAt = now;
        this.version++;
    }
}
