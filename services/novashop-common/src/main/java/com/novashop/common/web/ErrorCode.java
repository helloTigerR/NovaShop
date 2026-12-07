package com.novashop.common.web;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 业务错误码枚举。分段见 docs/05 §3.3。
 * 错误码一经发布不得复用；新增必须追加，禁止改语义。
 */
@Getter
public enum ErrorCode {

    // ---- 通用 COM-1xxx ----
    INTERNAL_ERROR("COM-1999", "服务内部错误", HttpStatus.INTERNAL_SERVER_ERROR),
    SERVICE_UNAVAILABLE("COM-1998", "服务暂不可用，请稍后重试", HttpStatus.SERVICE_UNAVAILABLE),
    BAD_REQUEST("COM-1001", "参数校验失败", HttpStatus.BAD_REQUEST),
    RATE_LIMITED("COM-1002", "请求过于频繁，请稍后重试", HttpStatus.TOO_MANY_REQUESTS),
    FORBIDDEN("COM-1003", "无权访问该资源", HttpStatus.FORBIDDEN),
    PRECONDITION_FAILED("COM-1004", "资源已被他人修改，请刷新后重试", HttpStatus.PRECONDITION_FAILED),

    // ---- identity IDN-2xxx ----
    UNAUTHORIZED("IDN-2001", "令牌过期或签名无效", HttpStatus.UNAUTHORIZED),
    USER_ALREADY_EXISTS("IDN-2002", "用户名或手机号已被注册", HttpStatus.CONFLICT),
    INVALID_CREDENTIALS("IDN-2003", "账号或密码错误", HttpStatus.UNAUTHORIZED),
    USER_NOT_FOUND("IDN-2004", "用户不存在", HttpStatus.NOT_FOUND),
    USER_DISABLED("IDN-2005", "账号已被禁用", HttpStatus.FORBIDDEN),

    // ---- catalog CAT-3xxx ----
    PRODUCT_NOT_FOUND("CAT-3001", "商品不存在", HttpStatus.NOT_FOUND),
    CATEGORY_NOT_FOUND("CAT-3002", "类目不存在", HttpStatus.BAD_REQUEST),

    // ---- inventory INV-4xxx ----
    STOCK_INSUFFICIENT("INV-4001", "库存不足", HttpStatus.CONFLICT),

    // ---- order ORD-5xxx ----
    ORDER_INVALID_STATE("ORD-5001", "订单状态不允许该操作", HttpStatus.CONFLICT),
    ORDER_NOT_FOUND("ORD-5002", "订单不存在", HttpStatus.NOT_FOUND),

    // ---- payment PAY-6xxx ----
    PAYMENT_INVALID_STATE("PAY-6001", "支付单状态不允许该操作", HttpStatus.CONFLICT),
    PAYMENT_NOT_FOUND("PAY-6002", "支付单不存在", HttpStatus.NOT_FOUND),
    SIGNATURE_INVALID("PAY-6003", "签名校验失败", HttpStatus.BAD_REQUEST),

    // ---- cart CRT-7xxx ----
    CART_OVER_LIMIT("CRT-7001", "购物车条目超上限", HttpStatus.CONFLICT),
    CART_ITEM_NOT_FOUND("CRT-7002", "购物车条目不存在", HttpStatus.NOT_FOUND);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
