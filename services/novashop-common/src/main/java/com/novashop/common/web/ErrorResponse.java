package com.novashop.common.web;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

/**
 * 统一错误响应。与 docs/05 §3.3 对齐（RFC 7807 语义）：
 * { code, message, details, type, instance, requestId, timestamp }
 */
@Getter
@Builder
public class ErrorResponse {

    private final String code;
    private final String message;
    private final List<FieldError> details;
    private final String type;
    private final String instance;
    private final String requestId;
    private final Instant timestamp;

    @Getter
    @Builder
    public static class FieldError {
        private final String field;
        private final String reason;
    }
}
