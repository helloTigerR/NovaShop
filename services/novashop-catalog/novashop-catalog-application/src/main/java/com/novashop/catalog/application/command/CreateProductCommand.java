package com.novashop.catalog.application.command;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

/** 创建商品命令（应用层输入）。 */
@Data
@Builder
public class CreateProductCommand {
    private String title;
    private String categoryId;
    private String description;
    private List<String> coverUrls;
    private List<SkuSpec> skus;

    @Data
    @Builder
    public static class SkuSpec {
        private Map<String, String> attributes;
        private long priceAmount;
    }
}
