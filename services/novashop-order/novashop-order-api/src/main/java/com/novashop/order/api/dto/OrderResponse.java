package com.novashop.order.api.dto;

import com.novashop.order.domain.model.OrderStatus;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/**
 * 订单响应。对应 contracts/openapi/order.yaml OrderView。
 */
@Data
@Builder
public class OrderResponse {
    private String orderId;
    private OrderStatus status;
    private long totalAmount;
    private long payableAmount;
    private String currency;
    private Instant expireAt;
}
