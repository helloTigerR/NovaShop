package com.novashop.order.application.port;

import java.util.List;

/** catalog 真实价格快照端口。 */
public interface CatalogPricingPort {

    List<SkuPrice> getPrices(List<String> skuIds);

    record SkuPrice(String skuId, String productId, String skuName, long priceAmount,
                    String currency, String status, long version) {
    }
}
