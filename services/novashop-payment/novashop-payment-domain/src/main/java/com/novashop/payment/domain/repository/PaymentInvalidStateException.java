package com.novashop.payment.domain.repository;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;

/** 支付单状态不允许该操作，错误码 PAY-6001。 */
public class PaymentInvalidStateException extends BusinessException {
    public PaymentInvalidStateException(String message) {
        super(ErrorCode.PAYMENT_INVALID_STATE, message);
    }
}
