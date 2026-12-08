package com.novashop.cart.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 加入购物车请求。对应 contracts/openapi/cart.yaml。 */
@Data
public class AddCartItemRequest {
    @NotBlank(message = "skuId 不能为空")
    private String skuId;

    @NotNull(message = "quantity 不能为空")
    @Min(value = 1, message = "quantity 必须在 1 到 999 之间")
    @Max(value = 999, message = "quantity 必须在 1 到 999 之间")
    private Integer quantity;

    private Boolean selected;
}
