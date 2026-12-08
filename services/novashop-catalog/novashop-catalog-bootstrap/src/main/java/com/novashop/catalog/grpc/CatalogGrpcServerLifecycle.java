package com.novashop.catalog.grpc;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** 普通 grpc-java Server 随 Spring 容器启动，并在关闭时优雅停止。 */
@Component
public class CatalogGrpcServerLifecycle implements SmartLifecycle {

    private final Server server;
    private volatile boolean running;

    public CatalogGrpcServerLifecycle(CatalogGrpcService catalogGrpcService,
                                      @Value("${novashop.grpc.port}") int port) {
        this.server = ServerBuilder.forPort(port).addService(catalogGrpcService).build();
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        try {
            server.start();
            running = true;
        } catch (IOException e) {
            throw new IllegalStateException("Catalog gRPC 服务启动失败", e);
        }
    }

    @Override
    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        server.shutdown();
        try {
            if (!server.awaitTermination(5, TimeUnit.SECONDS)) {
                server.shutdownNow();
                server.awaitTermination(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            server.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running && !server.isShutdown() && !server.isTerminated();
    }
}
