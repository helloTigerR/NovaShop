package com.novashop.catalog.application.handler;

import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 商品聚合领域规则：乐观锁、版本递增、软删幂等。 */
class ProductDomainTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");

    private Product newProduct() {
        return Product.createOnSale("10001", "无线降噪耳机", "20002", "主动降噪",
                List.of(), List.of(new Sku("10001-1", Map.of("color", "黑色"), 9950, ProductStatus.ON_SALE)),
                NOW);
    }

    @Test
    void updateWithMatchingVersionIncrementsVersion() {
        Product p = newProduct();
        assertEquals(1, p.getVersion());

        p.update("新标题", "20002", "新描述", List.of(),
                List.of(new Sku("10001-1", Map.of("color", "黑色"), 8990, ProductStatus.ON_SALE)),
                1, NOW);

        assertEquals("新标题", p.getTitle());
        assertEquals(2, p.getVersion());
        assertEquals(8990, p.getMinPriceAmount());
    }

    @Test
    void updateWithStaleVersionRejected() {
        Product p = newProduct();

        BusinessException ex = assertThrows(BusinessException.class, () ->
                p.update("新标题", "20002", null, List.of(), List.of(), 99, NOW));

        assertEquals(ErrorCode.PRECONDITION_FAILED, ex.getErrorCode());
        assertEquals(1, p.getVersion());
        assertEquals("无线降噪耳机", p.getTitle());
    }

    @Test
    void deleteIsSoftAndIdempotent() {
        Product p = newProduct();
        p.delete(NOW);
        assertTrue(p.isDeleted());
        assertEquals(ProductStatus.DELETED, p.getStatus());
        long versionAfterDelete = p.getVersion();

        // 重复删除不再递增版本
        p.delete(NOW);
        assertEquals(versionAfterDelete, p.getVersion());
    }

    @Test
    void updateDeletedProductRejected() {
        Product p = newProduct();
        p.delete(NOW);

        BusinessException ex = assertThrows(BusinessException.class, () ->
                p.update("x", "20002", null, List.of(), List.of(), p.getVersion(), NOW));
        assertEquals(ErrorCode.PRODUCT_NOT_FOUND, ex.getErrorCode());
    }
}
