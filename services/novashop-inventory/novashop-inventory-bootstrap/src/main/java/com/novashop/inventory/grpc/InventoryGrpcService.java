package com.novashop.inventory.grpc;

import com.google.protobuf.Timestamp;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.inventory.application.DeductStockResult;
import com.novashop.inventory.application.command.DeductStockCommand;
import com.novashop.inventory.application.command.ReserveStockCommand;
import com.novashop.inventory.application.handler.DeductStockHandler;
import com.novashop.inventory.application.handler.ReserveStockHandler;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.model.StockReservationConflictException;
import com.novashop.inventory.v1.DeductStockRequest;
import com.novashop.inventory.v1.DeductStockResponse;
import com.novashop.inventory.v1.InventoryServiceGrpc;
import com.novashop.inventory.v1.ReserveStockRequest;
import com.novashop.inventory.v1.ReserveStockResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 库存 gRPC 适配器；实现 ReserveStock / DeductStock，其余 RPC 保留基类 UNIMPLEMENTED。 */
@Component
@RequiredArgsConstructor
public class InventoryGrpcService extends InventoryServiceGrpc.InventoryServiceImplBase {

    private final ReserveStockHandler reserveStockHandler;
    private final DeductStockHandler deductStockHandler;

    @Override
    public void reserveStock(ReserveStockRequest request, StreamObserver<ReserveStockResponse> responseObserver) {
        try {
            ReserveStockCommand command = ReserveStockCommand.builder()
                    .orderId(request.getOrderId())
                    .items(request.getItemsList().stream()
                            .map(item -> new ReserveStockCommand.Item(item.getSkuId(), item.getQuantity()))
                            .toList())
                    .expireSeconds(request.getExpireSeconds())
                    .build();
            StockReservation reservation = reserveStockHandler.handle(command);
            Timestamp expireAt = Timestamp.newBuilder()
                    .setSeconds(reservation.getExpireAt().getEpochSecond())
                    .setNanos(reservation.getExpireAt().getNano())
                    .build();
            responseObserver.onNext(ReserveStockResponse.newBuilder()
                    .setReservationId(reservation.getReservationId())
                    .setExpireAt(expireAt)
                    .build());
            responseObserver.onCompleted();
        } catch (StockReservationConflictException ex) {
            responseObserver.onError(Status.FAILED_PRECONDITION.withDescription(ex.getMessage()).asRuntimeException());
        } catch (BusinessException ex) {
            if (ex.getErrorCode() == ErrorCode.STOCK_INSUFFICIENT) {
                responseObserver.onError(Status.RESOURCE_EXHAUSTED
                        .withDescription(ErrorCode.STOCK_INSUFFICIENT.getCode() + ": " + ex.getMessage())
                        .asRuntimeException());
            } else {
                responseObserver.onError(Status.INTERNAL.withDescription("库存预占失败").asRuntimeException());
            }
        } catch (IllegalArgumentException ex) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(ex.getMessage()).asRuntimeException());
        } catch (RuntimeException ex) {
            responseObserver.onError(Status.INTERNAL.withDescription("库存预占失败").asRuntimeException());
        }
    }

    @Override
    public void deductStock(DeductStockRequest request, StreamObserver<DeductStockResponse> responseObserver) {
        try {
            DeductStockCommand command = DeductStockCommand.builder()
                    .orderId(request.getOrderId())
                    .build();
            DeductStockResult result = deductStockHandler.handle(command);
            responseObserver.onNext(DeductStockResponse.newBuilder()
                    .setDeducted(result.deducted())
                    .build());
            responseObserver.onCompleted();
        } catch (IllegalArgumentException ex) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription(ex.getMessage()).asRuntimeException());
        } catch (RuntimeException ex) {
            responseObserver.onError(Status.INTERNAL.withDescription("库存扣减失败").asRuntimeException());
        }
    }
}
