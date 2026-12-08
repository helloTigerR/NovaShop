package com.novashop.catalog.grpc;

import com.novashop.catalog.application.handler.SkuPriceQueryHandler;
import com.novashop.catalog.application.query.SkuPriceSnapshot;
import com.novashop.catalog.v1.BatchGetSkuPriceRequest;
import com.novashop.catalog.v1.BatchGetSkuPriceResponse;
import com.novashop.catalog.v1.CatalogServiceGrpc;
import com.novashop.catalog.v1.ProductStatus;
import com.novashop.catalog.v1.SkuPriceView;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Catalog gRPC 适配器；未实现的 RPC 保留生成基类的 UNIMPLEMENTED 行为。 */
@Component
@RequiredArgsConstructor
public class CatalogGrpcService extends CatalogServiceGrpc.CatalogServiceImplBase {

    private final SkuPriceQueryHandler skuPriceQueryHandler;

    @Override
    public void batchGetSkuPrice(BatchGetSkuPriceRequest request,
                                 StreamObserver<BatchGetSkuPriceResponse> responseObserver) {
        responseObserver.onNext(BatchGetSkuPriceResponse.newBuilder()
                .addAllSkus(skuPriceQueryHandler.handle(request.getSkuIdsList()).stream()
                        .map(CatalogGrpcService::toProto)
                        .toList())
                .build());
        responseObserver.onCompleted();
    }

    private static SkuPriceView toProto(SkuPriceSnapshot snapshot) {
        return SkuPriceView.newBuilder()
                .setSkuId(snapshot.skuId())
                .setProductId(snapshot.productId())
                .setSkuName(snapshot.skuName())
                .setPriceAmount(snapshot.priceAmount())
                .setCurrency(snapshot.currency())
                .setStatus(ProductStatus.valueOf("PRODUCT_STATUS_" + snapshot.status().name()))
                .setVersion(snapshot.version())
                .build();
    }
}
