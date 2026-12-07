package com.novashop.catalog.application.handler;

import com.novashop.catalog.api.dto.ProductSummary;
import com.novashop.catalog.application.command.CreateProductCommand;
import com.novashop.catalog.application.port.ProductCache;
import com.novashop.catalog.application.port.ProductEventPublisher;
import com.novashop.catalog.application.service.ProductSkuFactory;
import com.novashop.catalog.application.service.ProductViewMapper;
import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.repository.CategoryRepository;
import com.novashop.catalog.domain.repository.ProductRepository;
import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 创建商品：类目校验 → 落库（DRAFT）→ 同事务写 Outbox CREATED 事件 → 失效缓存。
 * 新建商品为 DRAFT，需上架后才对前台可见（运营后台语义）。
 */
@Component
@RequiredArgsConstructor
public class CreateProductHandler {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductEventPublisher eventPublisher;
    private final ProductCache productCache;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    @Transactional
    public ProductSummary handle(CreateProductCommand cmd) {
        if (!categoryRepository.existsById(cmd.getCategoryId())) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
        }
        String productId = idGenerator.nextIdString();
        // 新建即上架（ON_SALE, version=1），下架走 DELETE
        Product product = Product.createOnSale(productId, cmd.getTitle(), cmd.getCategoryId(),
                cmd.getDescription(), cmd.getCoverUrls(),
                ProductSkuFactory.buildSkus(productId, cmd.getSkus()), clock.now());

        productRepository.save(product);
        eventPublisher.publishProductChanged(product, ProductEventPublisher.ChangeType.CREATED);
        productCache.evict(productId);
        return ProductViewMapper.toSummary(product);
    }
}
