package com.novashop.payment.application.command;

import com.novashop.payment.domain.model.PaymentStatus;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/** 创建支付单结果。 */
@Data
@Builder
public class CreatePaymentResult {
    private String paymentId;
    private PaymentStatus status;
    private Instant expireAt;
    private Map<String, String> payParams;
}
