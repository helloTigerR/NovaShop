package com.novashop.catalog.infrastructure.repository;

import com.novashop.catalog.domain.model.Product;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryProductRepositoryTest {

    @Test
    void findsProductsBySkuBatchWithoutCreatingUnknownSkus() {
        InMemoryProductRepository repository = new InMemoryProductRepository();
        repository.seed();

        List<Product> result = repository.findBySkuIds(List.of("10001-2", "ghost", "10002-1"));

        assertEquals(2, result.size());
        assertTrue(result.stream().anyMatch(p -> p.getProductId().equals("10001")));
        assertTrue(result.stream().anyMatch(p -> p.getProductId().equals("10002")));
        assertTrue(result.stream().flatMap(p -> p.getSkus().stream())
                .noneMatch(s -> s.getSkuId().equals("ghost")));
    }

    @Test
    void emptySkuRequestReturnsEmptyResult() {
        InMemoryProductRepository repository = new InMemoryProductRepository();
        repository.seed();

        assertTrue(repository.findBySkuIds(List.of()).isEmpty());
    }
}
