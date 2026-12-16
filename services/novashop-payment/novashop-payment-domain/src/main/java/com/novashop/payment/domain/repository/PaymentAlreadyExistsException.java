package com.novashop.payment.domain.repository;

/** order_id 唯一键冲突，调用方应回读已存在的支付单（幂等）。 */
public class PaymentAlreadyExistsException extends RuntimeException {
    public PaymentAlreadyExistsException() {
        super("支付单已存在");
    }
}
