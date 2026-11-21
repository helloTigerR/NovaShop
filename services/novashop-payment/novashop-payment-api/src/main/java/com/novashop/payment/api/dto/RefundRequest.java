package com.novashop.payment.api.dto;

import jakarta.validation.constraints.Min;
import lombok.Data;

/** 退款请求。对应 contracts/openapi/payment.yaml。 */
@Data
public class RefundRequest {
    @Min(value = 1, message = "amount 必须为正整数")
    private long amount;
    private String reason;
}
