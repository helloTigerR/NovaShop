package com.novashop.catalog.application.handler;

import com.novashop.catalog.application.query.SkuPriceSnapshot;
import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;
import com.novashop.catalog.domain.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SkuPriceQueryHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");

    private ProductRepository productRepository;
    private SkuPriceQueryHandler handler;

    @BeforeEach
    void setUp() {
        productRepository = mock(ProductRepository.class);
        handler = new SkuPriceQueryHandler(productRepository);
    }

    @Test
    void returnsRealPriceNameStatusAndProductVersion() {
        Sku sku = new Sku("10001-1", Map.of("color", "黑色", "size", "L"),
                9950, ProductStatus.ON_SALE);
        when(productRepository.findBySkuIds(anyCollection()))
                .thenReturn(List.of(product("10001", ProductStatus.ON_SALE, sku)));

        List<SkuPriceSnapshot> result = handler.handle(List.of("10001-1"));

        assertEquals(1, result.size());
        SkuPriceSnapshot snapshot = result.get(0);
        assertEquals("10001-1", snapshot.skuId());
        assertEquals("10001", snapshot.productId());
        assertEquals("无线降噪耳机 L 黑色", snapshot.skuName());
        assertEquals(9950, snapshot.priceAmount());
        assertEquals("CNY", snapshot.currency());
        assertEquals(ProductStatus.ON_SALE, snapshot.status());
        assertEquals(7, snapshot.version());
    }

    @Test
    void productAndSkuMustBothBeOnSale() {
        Product offSaleProduct = product("10001", ProductStatus.OFF_SALE,
                new Sku("10001-1", Map.of(), 9950, ProductStatus.ON_SALE));
        Product offSaleSkuProduct = product("10002", ProductStatus.ON_SALE,
                new Sku("10002-1", Map.of(), 7990, ProductStatus.OFF_SALE));
        when(productRepository.findBySkuIds(anyCollection()))
                .thenReturn(List.of(offSaleProduct, offSaleSkuProduct));

        List<SkuPriceSnapshot> result = handler.handle(List.of("10001-1", "10002-1"));

        assertEquals(ProductStatus.OFF_SALE, result.get(0).status());
        assertEquals(ProductStatus.OFF_SALE, result.get(1).status());
    }

    @Test
    @SuppressWarnings("unchecked")
    void keepsRequestOrderAndOmitsMissingAndDuplicateSkus() {
        Product product = product("10001", ProductStatus.ON_SALE,
                new Sku("10001-1", Map.of("color", "黑色"), 9950, ProductStatus.ON_SALE));
        when(productRepository.findBySkuIds(anyCollection())).thenReturn(List.of(product));

        List<SkuPriceSnapshot> result = handler.handle(
                List.of("ghost", "10001-1", "10001-1"));

        assertEquals(List.of("10001-1"), result.stream().map(SkuPriceSnapshot::skuId).toList());
        ArgumentCaptor<Collection<String>> skuIds = ArgumentCaptor.forClass(Collection.class);
        verify(productRepository).findBySkuIds(skuIds.capture());
        assertEquals(List.of("ghost", "10001-1"), List.copyOf(skuIds.getValue()));
    }

    @Test
    void emptyOrBlankRequestDoesNotQueryRepository() {
        assertTrue(handler.handle(List.of()).isEmpty());
        assertTrue(handler.handle(List.of("", " ")).isEmpty());
        verifyNoInteractions(productRepository);
    }

    private static Product product(String productId, ProductStatus status, Sku sku) {
        return Product.reconstitute(productId, "无线降噪耳机", "20002", status, "主动降噪",
                List.of(), List.of(sku), 0, 7, NOW, NOW, null);
    }
}
