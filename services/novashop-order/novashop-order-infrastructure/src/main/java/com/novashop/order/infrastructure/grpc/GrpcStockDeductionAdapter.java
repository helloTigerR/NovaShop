package com.novashop.order.infrastructure.grpc;

import com.novashop.inventory.v1.DeductStockRequest;
import com.novashop.inventory.v1.DeductStockResponse;
import com.novashop.inventory.v1.InventoryServiceGrpc;
import com.novashop.order.application.port.StockDeductionPort;
import io.grpc.ManagedChannel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/** inventory DeductStock 客户端，1s deadline；异常抛出以触发 Kafka 重投。 */
@Component
public class GrpcStockDeductionAdapter implements StockDeductionPort {

    private final InventoryServiceGrpc.InventoryServiceBlockingStub stub;

    public GrpcStockDeductionAdapter(@Qualifier("inventoryChannel") ManagedChannel channel) {
        this.stub = InventoryServiceGrpc.newBlockingStub(channel);
    }

    @Override
    public boolean deduct(String orderId) {
        DeductStockRequest request = DeductStockRequest.newBuilder()
                .setOrderId(orderId)
                .build();
        DeductStockResponse response = stub.withDeadlineAfter(1L, TimeUnit.SECONDS)
                .deductStock(request);
        return response.getDeducted();
    }
}
