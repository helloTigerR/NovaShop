package com.novashop.catalog.domain.model;

import lombok.Value;

/** 类目实体（类目树由应用层组装）。 */
@Value
public class Category {
    String categoryId;
    String name;
    String parentId;
    int sort;
}
