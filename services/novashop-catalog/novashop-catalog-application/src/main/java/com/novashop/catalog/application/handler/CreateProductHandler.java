package com.novashop.catalog.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.catalog.api.dto.ProductSummary;
import com.novashop.catalog.application.command.CreateProductCommand;
import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;
import com.novashop.catalog.domain.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 创建商品命令处理器。
 * <p>
 * 完整流程：建商品 → 落库 → 写 Outbox（product.changed）→ CDC 同步到 search。
 * 本骨架跳过事件发布，实现可启动链路。
 */
@Component
@RequiredArgsConstructor
public class CreateProductHandler {

    private final ProductRepository productRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public ProductSummary handle(CreateProductCommand cmd) {
        String productId = idGenerator.nextIdString();
        List<Sku> skus = cmd.getSkus().stream()
                .map(s -> new Sku(productId + "-" + idGenerator.nextIdString(),
                        s.getAttributes(), s.getPriceAmount(), ProductStatus.DRAFT))
                .collect(Collectors.toList());

        Product product = new Product(productId, cmd.getTitle(), cmd.getCategoryId(),
                cmd.getDescription(), skus, clock.now());
        Product saved = productRepository.save(product);

        return ProductSummary.builder()
                .productId(saved.getProductId())
                .title(saved.getTitle())
                .categoryId(saved.getCategoryId())
                .status(saved.getStatus())
                .minPriceAmount(saved.getMinPriceAmount())
                .build();
    }
}
