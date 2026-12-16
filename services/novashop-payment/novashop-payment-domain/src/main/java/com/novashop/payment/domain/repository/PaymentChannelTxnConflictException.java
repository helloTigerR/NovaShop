package com.novashop.payment.domain.repository;

/** channel_txn_id 唯一键冲突，说明该渠道交易号已被处理（幂等）。 */
public class PaymentChannelTxnConflictException extends RuntimeException {
    public PaymentChannelTxnConflictException() {
        super("渠道交易号已存在");
    }
}
