package com.novashop.catalog.infrastructure.repository;

import com.novashop.catalog.domain.model.Category;
import com.novashop.catalog.domain.repository.CategoryRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.List;

/** 类目内存仓储，仅 local profile。种子与 Flyway V1 一致。 */
@Repository
@Profile("local")
public class InMemoryCategoryRepository implements CategoryRepository {

    private final List<Category> categories = List.of(
            new Category("20001", "数码", null, 1),
            new Category("20002", "耳机", "20001", 1),
            new Category("20003", "音箱", "20001", 2));

    @Override
    public List<Category> findAll() {
        return categories;
    }

    @Override
    public boolean existsById(String categoryId) {
        return categories.stream().anyMatch(c -> c.getCategoryId().equals(categoryId));
    }
}
