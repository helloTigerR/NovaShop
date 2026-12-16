package com.novashop.order.application.service;

import com.novashop.order.api.dto.OrderDetailResponse;
import com.novashop.order.api.dto.OrderResponse;
import com.novashop.order.domain.model.Order;

import java.util.stream.Collectors;

/** 订单 API 视图映射。 */
public final class OrderViewMapper {

    private OrderViewMapper() {
    }

    public static OrderResponse toResponse(Order order) {
        return OrderResponse.builder()
                .orderId(order.getOrderId())
                .status(order.getStatus())
                .totalAmount(order.getTotalAmount())
                .payableAmount(order.getPayableAmount())
                .currency(order.getCurrency())
                .expireAt(order.getExpireAt())
                .build();
    }

    public static OrderDetailResponse toDetail(Order order) {
        return OrderDetailResponse.builder()
                .orderId(order.getOrderId())
                .status(order.getStatus())
                .totalAmount(order.getTotalAmount())
                .payableAmount(order.getPayableAmount())
                .currency(order.getCurrency())
                .items(order.getItems().stream().map(item -> OrderDetailResponse.Item.builder()
                        .skuId(item.getSkuId())
                        .skuName(item.getSkuName())
                        .quantity(item.getQuantity())
                        .unitPriceAmount(item.getUnitPriceAmount())
                        .subtotalAmount(item.subtotalAmount())
                        .build()).collect(Collectors.toList()))
                .createdAt(order.getCreatedAt())
                .expireAt(order.getExpireAt())
                .paidAt(order.getPaidAt())
                .build();
    }
}
