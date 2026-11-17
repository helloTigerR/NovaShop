package com.novashop.common.context;

import com.novashop.common.web.RequestIdHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 请求上下文过滤器。
 * 从网关注入的头中解析 requestId/userId/tenantId/traceParent，
 * 写入 {@link RequestContext}、{@link RequestIdHolder} 与 MDC（供日志采集），
 * 响应结束时清理。
 */
public class RequestContextFilter extends OncePerRequestFilter {

    private static final String HEADER_REQUEST_ID = "X-Request-Id";
    private static final String HEADER_USER_ID = "X-User-Id";
    private static final String HEADER_TENANT_ID = "X-Tenant-Id";
    private static final String HEADER_TRACE_PARENT = "traceparent";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = request.getHeader(HEADER_REQUEST_ID);
        if (requestId == null || requestId.isBlank()) {
            requestId = java.util.UUID.randomUUID().toString().replace("-", "");
        }
        String userId = request.getHeader(HEADER_USER_ID);
        String tenantId = request.getHeader(HEADER_TENANT_ID);
        String traceParent = request.getHeader(HEADER_TRACE_PARENT);

        RequestContext ctx = RequestContext.create(requestId, userId, tenantId, traceParent);
        RequestContext.set(ctx);
        RequestIdHolder.set(requestId);
        // 写入 MDC，供 logback/OTel 日志关联
        MDC.put("requestId", requestId);
        if (traceParent != null && !traceParent.isBlank()) {
            // W3C traceparent: version-traceid-spanid-flags
            String[] parts = traceParent.split("-");
            if (parts.length >= 3) {
                MDC.put("traceId", parts[1]);
                MDC.put("spanId", parts[2]);
            }
        }
        // 将 requestId 回写到响应头，便于客户端关联
        response.setHeader(HEADER_REQUEST_ID, requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            RequestContext.clear();
            RequestIdHolder.clear();
            MDC.clear();
        }
    }
}
