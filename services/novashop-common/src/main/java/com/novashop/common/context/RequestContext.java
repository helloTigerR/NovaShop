package com.novashop.common.context;

/**
 * 请求上下文，承载全链路透传字段。
 * 由网关注入 {@code X-Request-Id / X-User-Id / X-Tenant-Id}，
 * 业务服务通过 Filter 解析后存入 ThreadLocal。
 */
public final class RequestContext {

    private static final ThreadLocal<RequestContext> HOLDER = new ThreadLocal<>();

    private final String requestId;
    private final String userId;
    private final String tenantId;
    private final String traceParent;

    private RequestContext(String requestId, String userId, String tenantId, String traceParent) {
        this.requestId = requestId;
        this.userId = userId;
        this.tenantId = tenantId;
        this.traceParent = traceParent;
    }

    public static RequestContext create(String requestId, String userId, String tenantId, String traceParent) {
        return new RequestContext(requestId, userId, tenantId, traceParent);
    }

    public static void set(RequestContext ctx) {
        HOLDER.set(ctx);
    }

    public static RequestContext current() {
        RequestContext ctx = HOLDER.get();
        if (ctx == null) {
            ctx = create(null, null, null, null);
            HOLDER.set(ctx);
        }
        return ctx;
    }

    public static void clear() {
        HOLDER.remove();
    }

    public String getRequestId() {
        return requestId;
    }

    public String getUserId() {
        return userId;
    }

    public String getTenantId() {
        return tenantId;
    }

    public String getTraceParent() {
        return traceParent;
    }
}
