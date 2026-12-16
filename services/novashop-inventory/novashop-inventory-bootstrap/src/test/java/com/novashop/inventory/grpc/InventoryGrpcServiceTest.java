package com.novashop.inventory.grpc;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.inventory.application.DeductStockResult;
import com.novashop.inventory.application.command.DeductStockCommand;
import com.novashop.inventory.application.command.ReserveStockCommand;
import com.novashop.inventory.application.handler.DeductStockHandler;
import com.novashop.inventory.application.handler.ReserveStockHandler;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.model.StockReservationConflictException;
import com.novashop.inventory.infrastructure.repository.InMemoryStockRepository;
import com.novashop.inventory.v1.DeductStockRequest;
import com.novashop.inventory.v1.DeductStockResponse;
import com.novashop.inventory.v1.ReleaseStockRequest;
import com.novashop.inventory.v1.ReleaseStockResponse;
import com.novashop.inventory.v1.ReserveStockRequest;
import com.novashop.inventory.v1.ReserveStockResponse;
import com.novashop.inventory.v1.StockItem;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InventoryGrpcServiceTest {

    private ReserveStockHandler handler;
    private DeductStockHandler deductHandler;
    private InventoryGrpcService service;

    @BeforeEach
    void setUp() {
        handler = mock(ReserveStockHandler.class);
        deductHandler = mock(DeductStockHandler.class);
        service = new InventoryGrpcService(handler, deductHandler);
    }

    @Test
    void reserveStockReturnsReservationAndExpiration() {
        Instant expireAt = Instant.parse("2026-12-09T00:30:00.123456789Z");
        StockReservation reservation = new StockReservation("reservation-1", "order-1",
                List.of(new StockReservation.Item("10001-1", 2)), "hash",
                expireAt.minusSeconds(1800), expireAt);
        when(handler.handle(any())).thenReturn(reservation);
        RecordingObserver<ReserveStockResponse> observer = new RecordingObserver<>();

        service.reserveStock(ReserveStockRequest.newBuilder()
                .setOrderId("order-1")
                .addItems(StockItem.newBuilder().setSkuId("10001-1").setQuantity(2))
                .setExpireSeconds(1800)
                .build(), observer);

        ArgumentCaptor<ReserveStockCommand> command = ArgumentCaptor.forClass(ReserveStockCommand.class);
        verify(handler).handle(command.capture());
        assertEquals("order-1", command.getValue().getOrderId());
        assertEquals(1800, command.getValue().getExpireSeconds());
        assertEquals("10001-1", command.getValue().getItems().get(0).getSkuId());
        assertEquals(2, command.getValue().getItems().get(0).getQuantity());
        assertEquals("reservation-1", observer.value.getReservationId());
        assertEquals(expireAt.getEpochSecond(), observer.value.getExpireAt().getSeconds());
        assertEquals(expireAt.getNano(), observer.value.getExpireAt().getNanos());
        assertTrue(observer.completed);
        assertNull(observer.error);
    }

    @Test
    void insufficientStockMapsToResourceExhaustedWithBusinessCode() {
        when(handler.handle(any())).thenThrow(new BusinessException(ErrorCode.STOCK_INSUFFICIENT, "库存不足"));
        RecordingObserver<ReserveStockResponse> observer = new RecordingObserver<>();

        service.reserveStock(ReserveStockRequest.newBuilder().setOrderId("order-1").build(), observer);

        StatusRuntimeException error = (StatusRuntimeException) observer.error;
        assertEquals(Status.RESOURCE_EXHAUSTED.getCode(), error.getStatus().getCode());
        assertTrue(error.getStatus().getDescription().contains("INV-4001"));
    }

    @Test
    void requestConflictMapsToFailedPrecondition() {
        when(handler.handle(any())).thenThrow(new StockReservationConflictException("order-1"));
        RecordingObserver<ReserveStockResponse> observer = new RecordingObserver<>();

        service.reserveStock(ReserveStockRequest.newBuilder().setOrderId("order-1").build(), observer);

        StatusRuntimeException error = (StatusRuntimeException) observer.error;
        assertEquals(Status.FAILED_PRECONDITION.getCode(), error.getStatus().getCode());
    }

    @Test
    void recoveryWithDifferentRemainingExpirationReplaysOriginalAndRejectsChangedItems() {
        Instant now = Instant.parse("2026-12-09T00:00:00Z");
        InMemoryStockRepository repository = new InMemoryStockRepository();
        SnowflakeIdGenerator idGenerator = mock(SnowflakeIdGenerator.class);
        when(idGenerator.nextIdString()).thenReturn("reservation-1", "reservation-2", "reservation-3");
        InventoryGrpcService recoveringService = new InventoryGrpcService(
                new ReserveStockHandler(repository, idGenerator,
                        new ClockProvider(Clock.fixed(now, ZoneOffset.UTC))),
                new DeductStockHandler(repository));
        RecordingObserver<ReserveStockResponse> initial = new RecordingObserver<>();
        RecordingObserver<ReserveStockResponse> replay = new RecordingObserver<>();
        RecordingObserver<ReserveStockResponse> changed = new RecordingObserver<>();

        recoveringService.reserveStock(reserveRequest(1800, 2), initial);
        recoveringService.reserveStock(reserveRequest(1795, 2), replay);
        recoveringService.reserveStock(reserveRequest(1795, 3), changed);

        assertNull(initial.error);
        assertNull(replay.error);
        assertEquals("reservation-1", initial.value.getReservationId());
        assertEquals(initial.value.getReservationId(), replay.value.getReservationId());
        assertEquals(initial.value.getExpireAt(), replay.value.getExpireAt());
        assertEquals(now.plusSeconds(1800).getEpochSecond(), replay.value.getExpireAt().getSeconds());
        assertEquals(998, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        StatusRuntimeException conflict = (StatusRuntimeException) changed.error;
        assertEquals(Status.FAILED_PRECONDITION.getCode(), conflict.getStatus().getCode());
        assertEquals(998, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
    }

    @Test
    void unimplementedRpcRemainsUnimplemented() {
        RecordingObserver<ReleaseStockResponse> observer = new RecordingObserver<>();

        service.releaseStock(ReleaseStockRequest.getDefaultInstance(), observer);

        StatusRuntimeException error = (StatusRuntimeException) observer.error;
        assertEquals(Status.UNIMPLEMENTED.getCode(), error.getStatus().getCode());
    }

    @Test
    void deductStockReturnsDeductedTrueAndPassesOrderId() {
        when(deductHandler.handle(any())).thenReturn(new DeductStockResult(true));
        RecordingObserver<DeductStockResponse> observer = new RecordingObserver<>();

        service.deductStock(DeductStockRequest.newBuilder().setOrderId("order-1").build(), observer);

        ArgumentCaptor<DeductStockCommand> command = ArgumentCaptor.forClass(DeductStockCommand.class);
        verify(deductHandler).handle(command.capture());
        assertEquals("order-1", command.getValue().getOrderId());
        assertTrue(observer.value.getDeducted());
        assertTrue(observer.completed);
        assertNull(observer.error);
    }

    @Test
    void deductStockReturnsDeductedFalseWhenNoReservation() {
        when(deductHandler.handle(any())).thenReturn(new DeductStockResult(false));
        RecordingObserver<DeductStockResponse> observer = new RecordingObserver<>();

        service.deductStock(DeductStockRequest.newBuilder().setOrderId("order-1").build(), observer);

        assertFalse(observer.value.getDeducted());
        assertNull(observer.error);
    }

    @Test
    void deductStockEndToEndReducesReservedAndIsIdempotent() {
        Instant now = Instant.parse("2026-12-09T00:00:00Z");
        InMemoryStockRepository repository = new InMemoryStockRepository();
        SnowflakeIdGenerator idGenerator = mock(SnowflakeIdGenerator.class);
        when(idGenerator.nextIdString()).thenReturn("reservation-1");
        InventoryGrpcService realService = new InventoryGrpcService(
                new ReserveStockHandler(repository, idGenerator,
                        new ClockProvider(Clock.fixed(now, ZoneOffset.UTC))),
                new DeductStockHandler(repository));
        RecordingObserver<ReserveStockResponse> reserved = new RecordingObserver<>();
        RecordingObserver<DeductStockResponse> first = new RecordingObserver<>();
        RecordingObserver<DeductStockResponse> replay = new RecordingObserver<>();
        RecordingObserver<DeductStockResponse> missing = new RecordingObserver<>();

        realService.reserveStock(ReserveStockRequest.newBuilder()
                .setOrderId("order-1")
                .addItems(StockItem.newBuilder().setSkuId("10001-1").setQuantity(2))
                .setExpireSeconds(1800)
                .build(), reserved);
        realService.deductStock(DeductStockRequest.newBuilder().setOrderId("order-1").build(), first);
        realService.deductStock(DeductStockRequest.newBuilder().setOrderId("order-1").build(), replay);
        realService.deductStock(DeductStockRequest.newBuilder().setOrderId("order-missing").build(), missing);

        assertNull(reserved.error);
        assertNull(first.error);
        assertNull(replay.error);
        assertNull(missing.error);
        assertTrue(first.value.getDeducted());
        assertTrue(replay.value.getDeducted());
        assertFalse(missing.value.getDeducted());
        assertEquals(998, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        assertEquals(0, repository.findBySkuId("10001-1").orElseThrow().getReservedQuantity());
    }

    private static ReserveStockRequest reserveRequest(long expireSeconds, int quantity) {
        return ReserveStockRequest.newBuilder()
                .setOrderId("order-1")
                .addItems(StockItem.newBuilder().setSkuId("10001-1").setQuantity(quantity))
                .setExpireSeconds(expireSeconds)
                .build();
    }

    private static class RecordingObserver<T> implements StreamObserver<T> {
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
