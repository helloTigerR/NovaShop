package com.novashop.catalog.application.handler;

import com.novashop.catalog.api.dto.ProductDetail;
import com.novashop.catalog.application.command.UpdateProductCommand;
import com.novashop.catalog.application.port.ProductCache;
import com.novashop.catalog.application.port.ProductEventPublisher;
import com.novashop.catalog.application.service.ProductSkuFactory;
import com.novashop.catalog.application.service.ProductViewMapper;
import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.repository.CategoryRepository;
import com.novashop.catalog.domain.repository.ProductRepository;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 全量更新商品：乐观锁校验 → 更新 → 同事务写 UPDATED 事件 → 失效缓存。 */
@Component
@RequiredArgsConstructor
public class UpdateProductHandler {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductEventPublisher eventPublisher;
    private final ProductCache productCache;
    private final ClockProvider clock;

    @Transactional
    public ProductDetail handle(UpdateProductCommand cmd) {
        Product product = productRepository.findById(cmd.getProductId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        if (!categoryRepository.existsById(cmd.getCategoryId())) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
        }

        product.update(cmd.getTitle(), cmd.getCategoryId(), cmd.getDescription(), cmd.getCoverUrls(),
                ProductSkuFactory.buildSkus(cmd.getProductId(), cmd.getSkus()), cmd.getVersion(), clock.now());

        productRepository.save(product);
        eventPublisher.publishProductChanged(product, ProductEventPublisher.ChangeType.UPDATED);
        productCache.evict(product.getProductId());
        return ProductViewMapper.toDetail(product);
    }
}
