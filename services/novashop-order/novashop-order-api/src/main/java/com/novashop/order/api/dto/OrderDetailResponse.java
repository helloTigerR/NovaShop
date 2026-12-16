package com.novashop.order.api.dto;

import com.novashop.order.domain.model.OrderStatus;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/** 真实订单详情，仅暴露 OrderDetail 契约已有字段。 */
@Data
@Builder
public class OrderDetailResponse {
    private String orderId;
    private OrderStatus status;
    private long totalAmount;
    private long payableAmount;
    private String currency;
    private List<Item> items;
    private Instant createdAt;
    private Instant expireAt;
    private Instant paidAt;

    @Data
    @Builder
    public static class Item {
        private String skuId;
        private String skuName;
        private int quantity;
        private long unitPriceAmount;
        private long subtotalAmount;
    }
}
