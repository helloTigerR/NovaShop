package com.novashop.payment.application.command;

import lombok.Builder;
import lombok.Data;

/** 创建支付单命令（应用层输入，来自 gRPC CreatePayment）。 */
@Data
@Builder
public class CreatePaymentCommand {
    private String orderId;
    private String userId;
    private long amount;
    private String currency;
    private String channel;
    private String idempotencyKey;
}
