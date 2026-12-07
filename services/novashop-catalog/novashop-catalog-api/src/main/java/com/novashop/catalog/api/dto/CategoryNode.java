package com.novashop.catalog.api.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 类目树节点。对应 contracts/openapi/catalog.yaml CategoryNode。 */
@Data
@Builder
public class CategoryNode {
    private String categoryId;
    private String name;
    private List<CategoryNode> children;
}
