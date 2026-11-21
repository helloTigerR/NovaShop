package com.novashop.catalog.domain.model;

import lombok.Value;

import java.util.Map;

/** SKU 值对象（不可变）。 */
@Value
public class Sku {
    String skuId;
    Map<String, String> attributes;
    long priceAmount;
    ProductStatus status;
}
