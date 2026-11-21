package com.novashop.search.api.dto;

import lombok.Builder;
import lombok.Data;

/** 检索命中项。对应 contracts/openapi/search.yaml SearchHit。 */
@Data
@Builder
public class SearchHit {
    private String productId;
    private String title;
    private long minPriceAmount;
    private String status;
}
