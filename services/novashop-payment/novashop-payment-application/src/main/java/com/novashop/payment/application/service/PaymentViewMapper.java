package com.novashop.payment.application.service;

import com.novashop.payment.api.dto.PaymentView;
import com.novashop.payment.domain.model.Payment;

/** 支付单聚合 → 对外视图映射。 */
public final class PaymentViewMapper {

    private PaymentViewMapper() {
    }

    public static PaymentView toView(Payment p) {
        return PaymentView.builder()
                .paymentId(p.getPaymentId())
                .orderId(p.getOrderId())
                .amount(p.getAmount())
                .currency(p.getCurrency())
                .channel(p.getChannel())
                .channelTxnId(p.getChannelTxnId())
                .status(p.getStatus())
                .createdAt(p.getCreatedAt())
                .succeededAt(p.getSucceededAt())
                .build();
    }
}
