package com.novashop.payment.api.dto;

import com.novashop.payment.domain.model.PaymentStatus;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/** 支付单视图。对应 contracts/openapi/payment.yaml PaymentView。 */
@Data
@Builder
public class PaymentView {
    private String paymentId;
    private String orderId;
    private long amount;
    private String currency;
    private String channel;
    private String channelTxnId;
    private PaymentStatus status;
    private Instant createdAt;
    private Instant succeededAt;
}
