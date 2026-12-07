package com.novashop.catalog.application.command;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 全量更新商品命令。 */
@Data
@Builder
public class UpdateProductCommand {
    private String productId;
    private String title;
    private String categoryId;
    private String description;
    private List<String> coverUrls;
    private List<CreateProductCommand.SkuSpec> skus;
    private long version;
}
