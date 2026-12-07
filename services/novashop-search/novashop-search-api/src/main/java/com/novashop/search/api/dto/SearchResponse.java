package com.novashop.search.api.dto;

import com.novashop.common.web.RequestIdHolder;
import lombok.Getter;

import java.util.List;

/**
 * 检索响应。对应 contracts/openapi/search.yaml：
 * ListResponse 字段 + degraded + searchAfter。
 */
@Getter
public class SearchResponse {

    private final List<SearchHit> data;
    private final long total;
    private final int from;
    private final int size;
    private final int totalPages;
    private final boolean degraded;
    private final String searchAfter;
    private final String requestId;

    public SearchResponse(List<SearchHit> data, long total, int from, int size,
                          boolean degraded, String searchAfter) {
        this.data = data;
        this.total = total;
        this.from = from;
        this.size = size;
        this.totalPages = size > 0 ? (int) Math.ceil((double) total / size) : 0;
        this.degraded = degraded;
        this.searchAfter = searchAfter;
        this.requestId = RequestIdHolder.get();
    }
}
