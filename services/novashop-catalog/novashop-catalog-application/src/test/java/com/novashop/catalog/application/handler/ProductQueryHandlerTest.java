package com.novashop.catalog.application.handler;

import com.novashop.catalog.api.dto.ProductDetail;
import com.novashop.catalog.application.port.ProductCache;
import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;
import com.novashop.catalog.domain.repository.CategoryRepository;
import com.novashop.catalog.domain.repository.ProductRepository;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 详情缓存：MISS→回源→HIT；不存在 → CAT-3001。 */
class ProductQueryHandlerTest {

    private ProductRepository productRepository;
    private ProductCache productCache;
    private ProductQueryHandler handler;
    private Product product;

    @BeforeEach
    void setUp() {
        productRepository = mock(ProductRepository.class);
        CategoryRepository categoryRepository = mock(CategoryRepository.class);
        // 真实内存缓存，验证回填与命中语义
        Map<String, ProductDetail> store = new ConcurrentHashMap<>();
        productCache = new ProductCache() {
            @Override
            public Optional<ProductDetail> get(String productId) {
                return Optional.ofNullable(store.get(productId));
            }

            @Override
            public void put(ProductDetail detail) {
                store.put(detail.getProductId(), detail);
            }

            @Override
            public void evict(String productId) {
                store.remove(productId);
            }
        };
        handler = new ProductQueryHandler(productRepository, categoryRepository, productCache);

        product = Product.createOnSale("10001", "无线降噪耳机", "20002", "主动降噪",
                List.of("https://cdn.example.com/p.jpg"),
                List.of(new Sku("10001-1", Map.of("color", "黑色"), 9950, ProductStatus.ON_SALE)),
                Instant.parse("2026-11-01T00:00:00Z"));
    }

    @Test
    void firstCallMissThenHit() {
        when(productRepository.findById("10001")).thenReturn(Optional.of(product));

        ProductQueryHandler.DetailResult first = handler.detail("10001");
        assertFalse(first.cacheHit());
        assertEquals(9950, first.detail().getMinPriceAmount());
        assertEquals(1, first.detail().getSkus().size());

        ProductQueryHandler.DetailResult second = handler.detail("10001");
        assertTrue(second.cacheHit());
        // 第二次应命中缓存，不再回源
        verify(productRepository, times(1)).findById("10001");
    }

    @Test
    void missingProductRejected() {
        when(productRepository.findById("ghost")).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> handler.detail("ghost"));
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, ex.getErrorCode());
    }
}
