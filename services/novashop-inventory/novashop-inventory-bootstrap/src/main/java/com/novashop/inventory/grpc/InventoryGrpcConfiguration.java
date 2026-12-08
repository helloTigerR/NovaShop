package com.novashop.inventory.grpc;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/** 普通 grpc-java Server 生命周期配置，不引入 Spring gRPC 框架。 */
@Configuration
public class InventoryGrpcConfiguration {

    @Bean(destroyMethod = "shutdown")
    public Server inventoryGrpcServer(InventoryGrpcService inventoryGrpcService,
                                      @Value("${novashop.grpc.port}") int port) throws IOException {
        return ServerBuilder.forPort(port)
                .addService(inventoryGrpcService)
                .build()
                .start();
    }
}
