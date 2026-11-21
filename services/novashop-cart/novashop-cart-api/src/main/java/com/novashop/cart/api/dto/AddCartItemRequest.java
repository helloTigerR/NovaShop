package com.novashop.cart.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 加入购物车请求。对应 contracts/openapi/cart.yaml。 */
@Data
public class AddCartItemRequest {
    @NotBlank(message = "skuId 不能为空")
    private String skuId;

    @Min(value = 1, message = "quantity 必须为正整数")
    private int quantity;
}
