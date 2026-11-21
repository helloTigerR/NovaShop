package com.novashop.catalog.api.dto;

import com.novashop.catalog.domain.model.ProductStatus;
import lombok.Builder;
import lombok.Data;

/** 商品列表摘要。对应 contracts/openapi/catalog.yaml ProductSummary。 */
@Data
@Builder
public class ProductSummary {
    private String productId;
    private String title;
    private String categoryId;
    private ProductStatus status;
    private long minPriceAmount;
    private String coverUrl;
    private int salesCount;
}
