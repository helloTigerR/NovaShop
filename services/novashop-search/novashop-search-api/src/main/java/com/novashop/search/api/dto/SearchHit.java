package com.novashop.search.api.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

/** 检索命中项。对应 contracts/openapi/search.yaml SearchHit。 */
@Data
@Builder
public class SearchHit {
    private String productId;
    private String title;
    private String categoryId;
    private String categoryName;
    private long priceAmount;
    private String coverUrl;
    private int salesCount;
    private Map<String, List<String>> highlight;
}
