package com.novashop.bff.domain.model;

import lombok.Value;

import java.util.List;

/**
 * 首页只读聚合模型（bff 上下文）。
 * bff 为通用域聚合层，无业务不变量；本类仅承载组装后的只读数据，不含领域行为。
 */
@Value
public class HomePage {
    List<String> banners;
    List<String> recommendedProductIds;
}
