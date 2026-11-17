package com.novashop.common.web;

import lombok.Getter;

/**
 * 统一成功响应结构。与 docs/05 §3.1 对齐：{ data, requestId }。
 * 列表响应使用 {@link com.novashop.common.web.PageResponse}。
 */
@Getter
public class ApiResponse<T> {

    private final T data;
    private final String requestId;

    private ApiResponse(T data, String requestId) {
        this.data = data;
        this.requestId = requestId;
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(data, RequestIdHolder.get());
    }

    public static <T> ApiResponse<T> ok(T data, String requestId) {
        return new ApiResponse<>(data, requestId);
    }
}
