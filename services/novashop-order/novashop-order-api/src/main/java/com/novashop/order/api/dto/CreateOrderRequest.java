package com.novashop.order.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 创建订单请求。对应 contracts/openapi/order.yaml CreateOrderRequest。
 */
@Data
public class CreateOrderRequest {

    @NotEmpty(message = "items 不能为空")
    private List<Item> items;

    @NotBlank(message = "addressId 不能为空")
    private String addressId;

    private String couponId;

    private String remark;

    @Data
    public static class Item {
        @NotBlank(message = "skuId 不能为空")
        private String skuId;

        @Min(value = 1, message = "quantity 必须为正整数")
        private int quantity;
    }
}
