package com.novashop.order.infrastructure.grpc;

import com.novashop.inventory.v1.InventoryServiceGrpc;
import com.novashop.inventory.v1.ReserveStockRequest;
import com.novashop.inventory.v1.ReserveStockResponse;
import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.exception.StockInsufficientException;
import com.novashop.order.application.port.InventoryReservationPort;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GrpcInventoryReservationAdapterTest {

    private final AtomicReference<Status.Code> responseCode = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();
    private Server server;
    private GrpcInventoryReservationAdapter adapter;

    @BeforeEach
    void setUp() throws IOException {
        String name = "inventory-test-" + System.nanoTime();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(new InventoryServiceGrpc.InventoryServiceImplBase() {
                    @Override
                    public void reserveStock(ReserveStockRequest request,
                                             StreamObserver<ReserveStockResponse> responseObserver) {
                        calls.incrementAndGet();
                        responseObserver.onError(Status.fromCode(responseCode.get()).asRuntimeException());
                    }
                }).build().start();
        ManagedChannel channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        adapter = new GrpcInventoryReservationAdapter(channel);
    }

    @AfterEach
    void tearDown() {
        server.shutdownNow();
    }

    @Test
    void onlyResourceExhaustedMeansInsufficientStock() {
        responseCode.set(Status.Code.RESOURCE_EXHAUSTED);
        assertThrows(StockInsufficientException.class, () -> adapter.reserve(command()));
        assertEquals(1, calls.get());
    }

    @Test
    void preconditionInvalidArgumentAndUnknownAreNotRetriedOrMisclassified() {
        for (Status.Code code : List.of(Status.Code.FAILED_PRECONDITION,
                Status.Code.INVALID_ARGUMENT, Status.Code.UNKNOWN)) {
            responseCode.set(code);
            assertThrows(DownstreamUnavailableException.class, () -> adapter.reserve(command()));
        }
        assertEquals(3, calls.get());
    }

    private static InventoryReservationPort.ReserveCommand command() {
        return new InventoryReservationPort.ReserveCommand("order-1", "key-1", 1800L,
                List.of(new InventoryReservationPort.Item("sku-1", 1)));
    }
}
