package com.novashop.catalog.infrastructure.persistence;

import com.novashop.catalog.domain.model.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JpaProductRepositoryTest {

    private ProductJpaRepository productJpa;
    private SkuJpaRepository skuJpa;
    private JpaProductRepository repository;

    @BeforeEach
    void setUp() {
        productJpa = mock(ProductJpaRepository.class);
        skuJpa = mock(SkuJpaRepository.class);
        repository = new JpaProductRepository(productJpa, skuJpa);
    }

    @Test
    void batchQueryAssemblesProductsWithOneAdditionalSkuQuery() {
        ProductJpaEntity product = productEntity();
        SkuJpaEntity sku = new SkuJpaEntity();
        sku.setSkuId("10001-1");
        sku.setProductId("10001");
        sku.setAttributes(Map.of("color", "黑色"));
        sku.setPriceAmount(9950);
        sku.setStatus("ON_SALE");
        List<String> requestedIds = List.of("10001-1", "ghost");
        when(productJpa.findBySkuIds(requestedIds)).thenReturn(List.of(product));
        when(skuJpa.findByProductIdIn(List.of("10001"))).thenReturn(List.of(sku));

        List<Product> result = repository.findBySkuIds(requestedIds);

        assertEquals(1, result.size());
        assertEquals("10001", result.get(0).getProductId());
        assertEquals(1, result.get(0).getSkus().size());
        assertEquals(9950, result.get(0).getSkus().get(0).getPriceAmount());
        verify(productJpa).findBySkuIds(requestedIds);
        verify(skuJpa).findByProductIdIn(List.of("10001"));
    }

    @Test
    void emptySkuRequestDoesNotHitDatabase() {
        assertTrue(repository.findBySkuIds(List.of()).isEmpty());
        verifyNoInteractions(productJpa, skuJpa);
    }

    private static ProductJpaEntity productEntity() {
        Instant now = Instant.parse("2026-12-01T00:00:00Z");
        ProductJpaEntity product = new ProductJpaEntity();
        product.setProductId("10001");
        product.setTitle("无线降噪耳机");
        product.setCategoryId("20002");
        product.setStatus("ON_SALE");
        product.setDescription("主动降噪");
        product.setCoverUrls(List.of());
        product.setSalesCount(0);
        product.setVersion(7);
        product.setCreatedAt(now);
        product.setUpdatedAt(now);
        return product;
    }
}
