package com.novashop.order.application.exception;

/** 下游超时或结果未知，不允许调用方推断业务失败。 */
public class DownstreamUnavailableException extends RuntimeException {
    public DownstreamUnavailableException(String service, Throwable cause) {
        super(service + " 服务暂不可用", cause);
    }
}
