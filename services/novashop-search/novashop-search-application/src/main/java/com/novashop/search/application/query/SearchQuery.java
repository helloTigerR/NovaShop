package com.novashop.search.application.query;

import lombok.Builder;
import lombok.Data;

/** 商品检索查询（应用层输入）。 */
@Data
@Builder
public class SearchQuery {
    private String keyword;
    private String categoryId;
    private Long minPrice;
    private Long maxPrice;
    private String sort;
    private int from;
    private int size;
    private String searchAfter;
}
