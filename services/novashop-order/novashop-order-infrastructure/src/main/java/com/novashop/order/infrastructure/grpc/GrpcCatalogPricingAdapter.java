package com.novashop.order.infrastructure.grpc;

import com.novashop.catalog.v1.BatchGetSkuPriceRequest;
import com.novashop.catalog.v1.BatchGetSkuPriceResponse;
import com.novashop.catalog.v1.CatalogServiceGrpc;
import com.novashop.catalog.v1.ProductStatus;
import com.novashop.catalog.v1.SkuPriceView;
import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.port.CatalogPricingPort;
import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/** catalog BatchGetSkuPrice 客户端，每次调用独立 150ms deadline。 */
@Component
public class GrpcCatalogPricingAdapter implements CatalogPricingPort {

    private final CatalogServiceGrpc.CatalogServiceBlockingStub stub;

    public GrpcCatalogPricingAdapter(@Qualifier("catalogChannel") ManagedChannel channel) {
        this.stub = CatalogServiceGrpc.newBlockingStub(channel);
    }

    @Override
    public List<SkuPrice> getPrices(List<String> skuIds) {
        try {
            BatchGetSkuPriceResponse response = stub
                    .withDeadlineAfter(150L, TimeUnit.MILLISECONDS)
                    .batchGetSkuPrice(BatchGetSkuPriceRequest.newBuilder().addAllSkuIds(skuIds).build());
            return response.getSkusList().stream().map(GrpcCatalogPricingAdapter::toPrice)
                    .collect(Collectors.toList());
        } catch (StatusRuntimeException e) {
            throw new DownstreamUnavailableException("catalog", e);
        }
    }

    private static SkuPrice toPrice(SkuPriceView view) {
        String status = view.getStatus() == ProductStatus.PRODUCT_STATUS_ON_SALE
                ? "ON_SALE" : view.getStatus().name();
        return new SkuPrice(view.getSkuId(), view.getProductId(), view.getSkuName(),
                view.getPriceAmount(), view.getCurrency(), status, view.getVersion());
    }
}
