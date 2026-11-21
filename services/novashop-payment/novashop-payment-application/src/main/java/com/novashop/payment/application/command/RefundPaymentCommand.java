package com.novashop.payment.application.command;

import lombok.Builder;
import lombok.Data;

/** 退款命令（应用层输入）。 */
@Data
@Builder
public class RefundPaymentCommand {
    private String paymentId;
    private long amount;
    private String reason;
}
