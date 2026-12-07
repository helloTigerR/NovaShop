package com.novashop.catalog.infrastructure.persistence;

import com.novashop.catalog.domain.model.Category;
import com.novashop.catalog.domain.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.stream.Collectors;

/** 类目仓储 JPA 实现（docker/prod）。 */
@Repository
@Profile("docker")
@RequiredArgsConstructor
public class JpaCategoryRepository implements CategoryRepository {

    private final CategoryJpaRepository jpa;

    @Override
    public List<Category> findAll() {
        return jpa.findAllByOrderBySortAsc().stream()
                .map(e -> new Category(e.getCategoryId(), e.getName(), e.getParentId(), e.getSort()))
                .collect(Collectors.toList());
    }

    @Override
    public boolean existsById(String categoryId) {
        return jpa.existsById(categoryId);
    }
}
