package com.novashop.catalog.api.dto;

import com.novashop.catalog.domain.model.ProductStatus;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

/** SKU 视图。对应 contracts/openapi/catalog.yaml SkuView。 */
@Data
@Builder
public class SkuView {
    private String skuId;
    private Map<String, String> attributes;
    private long priceAmount;
    private ProductStatus status;
}
