package com.novashop.cart.api.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/** 批量选择请求；skuIds 缺省或为空表示全部。 */
@Data
public class SelectCartItemsRequest {
    private List<String> skuIds;

    @NotNull(message = "selected 不能为空")
    private Boolean selected;
}
