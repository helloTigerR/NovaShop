package com.novashop.catalog.application.service;

import com.novashop.catalog.api.dto.ProductDetail;
import com.novashop.catalog.api.dto.ProductSummary;
import com.novashop.catalog.api.dto.SkuView;
import com.novashop.catalog.domain.model.Product;

import java.util.stream.Collectors;

/** 商品聚合 → 对外视图。 */
public final class ProductViewMapper {

    private ProductViewMapper() {
    }

    public static ProductDetail toDetail(Product p) {
        return ProductDetail.builder()
                .productId(p.getProductId())
                .title(p.getTitle())
                .categoryId(p.getCategoryId())
                .status(p.getStatus())
                .description(p.getDescription())
                .coverUrls(p.getCoverUrls())
                .minPriceAmount(p.getMinPriceAmount())
                .skus(p.getSkus().stream()
                        .map(s -> SkuView.builder()
                                .skuId(s.getSkuId())
                                .attributes(s.getAttributes())
                                .priceAmount(s.getPriceAmount())
                                .status(s.getStatus())
                                .build())
                        .collect(Collectors.toList()))
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .version(p.getVersion())
                .build();
    }

    public static ProductSummary toSummary(Product p) {
        return ProductSummary.builder()
                .productId(p.getProductId())
                .title(p.getTitle())
                .categoryId(p.getCategoryId())
                .status(p.getStatus())
                .minPriceAmount(p.getMinPriceAmount())
                .coverUrl(p.getCoverUrl())
                .salesCount(p.getSalesCount())
                .build();
    }
}
