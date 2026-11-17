package com.novashop.common.web;

/**
 * 请求 ID 持有器（ThreadLocal），由 RequestContextFilter 设置。
 * 用于在不直接访问 RequestContext 的地方（如静态工具）获取 requestId。
 */
public final class RequestIdHolder {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private RequestIdHolder() {
    }

    public static void set(String requestId) {
        HOLDER.set(requestId);
    }

    public static String get() {
        String id = HOLDER.get();
        return id != null ? id : "unknown";
    }

    public static void clear() {
        HOLDER.remove();
    }
}
