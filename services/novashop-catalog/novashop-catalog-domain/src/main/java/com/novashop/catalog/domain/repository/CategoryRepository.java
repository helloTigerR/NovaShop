package com.novashop.catalog.domain.repository;

import com.novashop.catalog.domain.model.Category;

import java.util.List;

/** 类目仓储接口。 */
public interface CategoryRepository {

    List<Category> findAll();

    boolean existsById(String categoryId);
}
