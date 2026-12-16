package com.novashop.order.infrastructure.grpc;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 复用明文 gRPC 常驻连接，并禁用通道透明重试。 */
@Configuration
public class OrderGrpcConfiguration {

    @Bean(name = "catalogChannel", destroyMethod = "shutdown")
    public ManagedChannel catalogChannel(
            @Value("${novashop.grpc.catalog-address}") String address) {
        ManagedChannel channel = ManagedChannelBuilder.forTarget(address).usePlaintext().disableRetry().build();
        channel.getState(true);
        return channel;
    }

    @Bean(name = "inventoryChannel", destroyMethod = "shutdown")
    public ManagedChannel inventoryChannel(
            @Value("${novashop.grpc.inventory-address}") String address) {
        ManagedChannel channel = ManagedChannelBuilder.forTarget(address).usePlaintext().disableRetry().build();
        channel.getState(true);
        return channel;
    }

    @Bean(name = "paymentChannel", destroyMethod = "shutdown")
    public ManagedChannel paymentChannel(
            @Value("${novashop.grpc.payment-address}") String address) {
        ManagedChannel channel = ManagedChannelBuilder.forTarget(address).usePlaintext().disableRetry().build();
        channel.getState(true);
        return channel;
    }
}
