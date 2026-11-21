package com.novashop.catalog.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/** 创建商品请求。对应 contracts/openapi/catalog.yaml ProductCreateRequest。 */
@Data
public class ProductCreateRequest {

    @NotBlank(message = "title 不能为空")
    private String title;

    @NotBlank(message = "categoryId 不能为空")
    private String categoryId;

    private String description;

    private List<String> coverUrls;

    @NotEmpty(message = "skus 不能为空")
    private List<SkuCreate> skus;

    @Data
    public static class SkuCreate {
        private Map<String, String> attributes;

        @Min(value = 0, message = "priceAmount 不能为负")
        private long priceAmount;
    }
}
