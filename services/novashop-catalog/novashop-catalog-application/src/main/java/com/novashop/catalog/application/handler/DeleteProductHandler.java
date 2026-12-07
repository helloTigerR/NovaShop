package com.novashop.catalog.application.handler;

import com.novashop.catalog.application.port.ProductCache;
import com.novashop.catalog.application.port.ProductEventPublisher;
import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.repository.ProductRepository;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 下架并软删除商品：状态 DELETED → 同事务写 DELETED 事件（search 删除索引）→ 失效缓存。 */
@Component
@RequiredArgsConstructor
public class DeleteProductHandler {

    private final ProductRepository productRepository;
    private final ProductEventPublisher eventPublisher;
    private final ProductCache productCache;
    private final ClockProvider clock;

    @Transactional
    public void handle(String productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        product.delete(clock.now());

        productRepository.save(product);
        eventPublisher.publishProductChanged(product, ProductEventPublisher.ChangeType.DELETED);
        productCache.evict(productId);
    }
}
