package com.novashop.catalog.application.handler;

import com.novashop.catalog.application.query.SkuPriceSnapshot;
import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;
import com.novashop.catalog.domain.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** checkout 批量取价：只返回仓储中真实存在的价格快照。 */
@Component
@RequiredArgsConstructor
public class SkuPriceQueryHandler {

    private static final String CURRENCY_CNY = "CNY";

    private final ProductRepository productRepository;

    public List<SkuPriceSnapshot> handle(Collection<String> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> requestedIds = skuIds.stream()
                .filter(Objects::nonNull)
                .filter(id -> !id.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (requestedIds.isEmpty()) {
            return List.of();
        }

        Map<String, SkuPriceSnapshot> prices = new HashMap<>();
        for (Product product : productRepository.findBySkuIds(requestedIds)) {
            for (Sku sku : product.getSkus()) {
                if (requestedIds.contains(sku.getSkuId())) {
                    prices.put(sku.getSkuId(), toSnapshot(product, sku));
                }
            }
        }
        return requestedIds.stream()
                .map(prices::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    private static SkuPriceSnapshot toSnapshot(Product product, Sku sku) {
        ProductStatus effectiveStatus = product.getStatus() == ProductStatus.ON_SALE
                ? sku.getStatus() : product.getStatus();
        return new SkuPriceSnapshot(sku.getSkuId(), product.getProductId(), buildSkuName(product, sku),
                sku.getPriceAmount(), CURRENCY_CNY, effectiveStatus, product.getVersion());
    }

    private static String buildSkuName(Product product, Sku sku) {
        return Stream.concat(Stream.of(product.getTitle()), sku.getAttributes().values().stream().sorted())
                .collect(Collectors.joining(" "));
    }
}
