package com.novashop.common.web;

import lombok.Getter;

import java.util.List;

/**
 * 统一列表响应结构。与 docs/05 §3.1 对齐：{ data, page, size, total, requestId }。
 */
@Getter
public class PageResponse<T> {

    private final List<T> data;
    private final int page;
    private final int size;
    private final long total;
    private final int totalPages;
    private final String requestId;

    private PageResponse(List<T> data, int page, int size, long total, String requestId) {
        this.data = data;
        this.page = page;
        this.size = size;
        this.total = total;
        this.totalPages = size > 0 ? (int) Math.ceil((double) total / size) : 0;
        this.requestId = requestId;
    }

    public static <T> PageResponse<T> of(List<T> data, int page, int size, long total) {
        return new PageResponse<>(data, page, size, total, RequestIdHolder.get());
    }
}
