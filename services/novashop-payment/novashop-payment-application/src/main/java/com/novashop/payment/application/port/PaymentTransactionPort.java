package com.novashop.payment.application.port;

import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;

/** 短事务写入端口：支付单与 Outbox 同提交/同回滚。 */
public interface PaymentTransactionPort {

    Payment create(Payment payment);

    Payment markSucceeded(Payment payment, OutboxItem succeededEvent);
}
