package com.novashop.cart.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 单条目 PATCH；两个字段都缺省为无副作用成功。 */
@Data
public class UpdateCartItemRequest {
    @Min(value = 1, message = "quantity 必须在 1 到 999 之间")
    @Max(value = 999, message = "quantity 必须在 1 到 999 之间")
    private Integer quantity;

    private Boolean selected;
}
