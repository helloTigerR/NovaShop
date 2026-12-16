package com.novashop.order.application.command;

import lombok.Builder;
import lombok.Data;

/** 发起支付命令（应用层输入）。 */
@Data
@Builder
public class PayOrderCommand {
    private String orderId;
    private String userId;
}
