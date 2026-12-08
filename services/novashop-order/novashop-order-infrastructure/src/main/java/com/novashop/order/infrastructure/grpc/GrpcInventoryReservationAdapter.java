package com.novashop.order.infrastructure.grpc;

import com.novashop.inventory.v1.InventoryServiceGrpc;
import com.novashop.inventory.v1.ReserveStockRequest;
import com.novashop.inventory.v1.ReserveStockResponse;
import com.novashop.inventory.v1.StockItem;
import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.exception.StockInsufficientException;
import com.novashop.order.application.port.InventoryReservationPort;
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

/** inventory ReserveStock 客户端，1s deadline，不自动重试。 */
@Component
public class GrpcInventoryReservationAdapter implements InventoryReservationPort {

    private final InventoryServiceGrpc.InventoryServiceBlockingStub stub;

    public GrpcInventoryReservationAdapter(@Qualifier("inventoryChannel") ManagedChannel channel) {
        this.stub = InventoryServiceGrpc.newBlockingStub(channel);
    }

    @Override
    public Reservation reserve(ReserveCommand command) {
        ReserveStockRequest.Builder request = ReserveStockRequest.newBuilder()
                .setOrderId(command.orderId())
                .setIdempotencyKey(command.idempotencyKey())
                .setExpireSeconds(command.expireSeconds());
        for (Item item : command.items()) {
            request.addItems(StockItem.newBuilder()
                    .setSkuId(item.skuId()).setQuantity(item.quantity()).build());
        }
        try {
            ReserveStockResponse response = stub.withDeadlineAfter(1L, TimeUnit.SECONDS)
                    .reserveStock(request.build());
            if (response.getReservationId().isBlank()) {
                throw new DownstreamUnavailableException("inventory", null);
            }
            Instant expireAt = response.hasExpireAt()
                    ? Instant.ofEpochSecond(response.getExpireAt().getSeconds(), response.getExpireAt().getNanos())
                    : null;
            return new Reservation(response.getReservationId(), expireAt);
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.RESOURCE_EXHAUSTED) {
                throw new StockInsufficientException();
            }
            // FAILED_PRECONDITION / INVALID_ARGUMENT / UNKNOWN 均不是库存不足；结果按未知处理。
            throw new DownstreamUnavailableException("inventory", e);
        }
    }
}
