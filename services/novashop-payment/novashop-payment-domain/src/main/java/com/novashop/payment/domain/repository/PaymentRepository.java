package com.novashop.payment.domain.repository;

import com.novashop.payment.domain.model.Payment;

import java.util.Optional;

/** 支付单仓储接口（领域层定义，基础设施层实现）。 */
public interface PaymentRepository {

    Payment save(Payment payment);

    Optional<Payment> findById(String paymentId);

    Optional<Payment> findByOrderId(String orderId);

    Optional<Payment> findByChannelTxnId(String channelTxnId);
}
