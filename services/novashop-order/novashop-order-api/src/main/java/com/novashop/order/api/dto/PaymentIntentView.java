package com.novashop.order.api.dto;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/** 支付意图视图，对应 contracts/openapi/order.yaml PaymentIntentView。 */
@Data
@Builder
public class PaymentIntentView {
    private String paymentId;
    private String orderId;
    private String channel;
    private long amount;
    private String currency;
    private String status;
    private Instant expireAt;
}
