package com.novashop.catalog.application.service;

import com.novashop.catalog.application.command.CreateProductCommand;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** SKU 组装：skuId 采用 {productId}-{序号} 的可读形式（与种子数据一致）。 */
public final class ProductSkuFactory {

    private ProductSkuFactory() {
    }

    public static List<Sku> buildSkus(String productId, List<CreateProductCommand.SkuSpec> specs) {
        List<Sku> skus = new java.util.ArrayList<>();
        int index = 1;
        for (CreateProductCommand.SkuSpec spec : specs) {
            Map<String, String> attributes = spec.getAttributes() == null ? Map.of() : spec.getAttributes();
            skus.add(new Sku(productId + "-" + index++, attributes, spec.getPriceAmount(), ProductStatus.ON_SALE));
        }
        return skus;
    }
}
