package com.novashop.order.application.command;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 创建订单命令（应用层输入）。
 */
@Data
@Builder
public class CreateOrderCommand {
    private String userId;
    private List<Item> items;
    private String addressId;
    private String couponId;
    private String remark;
    private String idempotencyKey;

    @Data
    @Builder
    public static class Item {
        private String skuId;
        private int quantity;
    }
}
