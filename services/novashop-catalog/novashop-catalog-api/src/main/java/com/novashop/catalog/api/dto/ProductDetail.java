package com.novashop.catalog.api.dto;

import com.novashop.catalog.domain.model.ProductStatus;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/** 商品详情。对应 contracts/openapi/catalog.yaml ProductDetail。 */
@Data
@Builder
public class ProductDetail {
    private String productId;
    private String title;
    private String categoryId;
    private ProductStatus status;
    private String description;
    private List<String> coverUrls;
    private long minPriceAmount;
    private List<SkuView> skus;
    private Instant createdAt;
    private Instant updatedAt;
    private long version;
}
