package com.novashop.catalog.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/** 全量更新商品请求。对应 contracts/openapi/catalog.yaml ProductUpdateRequest。 */
@Data
public class ProductUpdateRequest {

    @NotBlank(message = "title 不能为空")
    private String title;

    @NotBlank(message = "categoryId 不能为空")
    private String categoryId;

    private String description;

    private List<String> coverUrls;

    @NotEmpty(message = "skus 不能为空")
    private List<ProductCreateRequest.SkuCreate> skus;

    /** 乐观锁版本号：与当前不一致返回 412（COM-1004）。 */
    @NotNull(message = "version 不能为空")
    @Min(value = 1, message = "version 必须 ≥ 1")
    private Long version;
}
