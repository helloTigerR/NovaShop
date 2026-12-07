package com.novashop.search.domain.model;

import lombok.Builder;
import lombok.Value;

/** 检索条件（对应 contracts/openapi/search.yaml 查询参数）。 */
@Value
@Builder
public class SearchCriteria {
    String keyword;
    String categoryId;
    Long minPrice;
    Long maxPrice;
    /** relevance / price_asc / price_desc / sales_desc / newest */
    String sort;
    int from;
    int size;
    String searchAfter;
}
