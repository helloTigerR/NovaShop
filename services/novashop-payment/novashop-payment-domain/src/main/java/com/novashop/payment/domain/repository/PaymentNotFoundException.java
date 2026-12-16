package com.novashop.payment.domain.repository;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;

/** 支付单不存在，错误码 PAY-6002。 */
public class PaymentNotFoundException extends BusinessException {
    public PaymentNotFoundException() {
        super(ErrorCode.PAYMENT_NOT_FOUND, "支付单不存在");
    }
}
