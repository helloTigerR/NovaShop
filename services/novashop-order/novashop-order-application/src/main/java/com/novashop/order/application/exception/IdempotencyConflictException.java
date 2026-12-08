package com.novashop.order.application.exception;

/** 同一幂等键对应了不同的规范化请求。 */
public class IdempotencyConflictException extends RuntimeException {
    public static final String CODE = "ORD-5003";

    public IdempotencyConflictException() {
        super("Idempotency-Key 已用于不同请求");
    }
}
