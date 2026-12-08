package com.novashop.catalog.grpc;

import com.novashop.catalog.application.handler.SkuPriceQueryHandler;
import com.novashop.catalog.application.query.SkuPriceSnapshot;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.v1.BatchGetSkuPriceRequest;
import com.novashop.catalog.v1.BatchGetSkuPriceResponse;
import com.novashop.catalog.v1.GetProductRequest;
import com.novashop.catalog.v1.GetProductResponse;
import com.novashop.catalog.v1.SkuPriceView;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CatalogGrpcServiceTest {

    private SkuPriceQueryHandler handler;
    private CatalogGrpcService service;

    @BeforeEach
    void setUp() {
        handler = mock(SkuPriceQueryHandler.class);
        service = new CatalogGrpcService(handler);
    }

    @Test
    void batchGetSkuPriceAdaptsApplicationSnapshotToProto() {
        SkuPriceSnapshot snapshot = new SkuPriceSnapshot("10001-1", "10001", "无线降噪耳机 黑色",
                9950, "CNY", ProductStatus.ON_SALE, 7);
        when(handler.handle(List.of("10001-1"))).thenReturn(List.of(snapshot));
        RecordingStreamObserver<BatchGetSkuPriceResponse> observer = new RecordingStreamObserver<>();

        service.batchGetSkuPrice(BatchGetSkuPriceRequest.newBuilder().addSkuIds("10001-1").build(), observer);

        assertTrue(observer.completed);
        assertNull(observer.error);
        assertEquals(1, observer.value.getSkusCount());
        SkuPriceView view = observer.value.getSkus(0);
        assertEquals("10001-1", view.getSkuId());
        assertEquals("10001", view.getProductId());
        assertEquals("无线降噪耳机 黑色", view.getSkuName());
        assertEquals(9950, view.getPriceAmount());
        assertEquals("CNY", view.getCurrency());
        assertEquals(com.novashop.catalog.v1.ProductStatus.PRODUCT_STATUS_ON_SALE, view.getStatus());
        assertEquals(7, view.getVersion());
    }

    @Test
    void otherRpcRemainsUnimplemented() {
        RecordingStreamObserver<GetProductResponse> observer = new RecordingStreamObserver<>();

        service.getProduct(GetProductRequest.newBuilder().setProductId("10001").build(), observer);

        assertNull(observer.value);
        StatusRuntimeException error = assertInstanceOf(StatusRuntimeException.class, observer.error);
        assertEquals(Status.Code.UNIMPLEMENTED, error.getStatus().getCode());
    }

    private static class RecordingStreamObserver<T> implements StreamObserver<T> {
        private T value;
        private Throwable error;
        private boolean completed;

        @Override
        public void onNext(T value) {
            this.value = value;
        }

        @Override
        public void onError(Throwable throwable) {
            this.error = throwable;
        }

        @Override
        public void onCompleted() {
            this.completed = true;
        }
    }
}
