package com.novashop.catalog.grpc;

import com.novashop.catalog.application.handler.SkuPriceQueryHandler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CatalogGrpcServerLifecycleTest {

    @Test
    void startsAndStopsGrpcServerWithSpringLifecycle() {
        CatalogGrpcService service = new CatalogGrpcService(mock(SkuPriceQueryHandler.class));
        CatalogGrpcServerLifecycle lifecycle = new CatalogGrpcServerLifecycle(service, 0);

        assertFalse(lifecycle.isRunning());
        try {
            lifecycle.start();
            assertTrue(lifecycle.isRunning());
        } finally {
            lifecycle.stop();
        }
        assertFalse(lifecycle.isRunning());
    }
}
