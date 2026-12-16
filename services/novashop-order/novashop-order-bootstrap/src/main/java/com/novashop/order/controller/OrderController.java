package com.novashop.order.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.order.api.dto.CreateOrderRequest;
import com.novashop.order.api.dto.OrderDetailResponse;
import com.novashop.order.api.dto.OrderResponse;
import com.novashop.order.api.dto.PaymentIntentView;
import com.novashop.order.application.command.CreateOrderCommand;
import com.novashop.order.application.command.PayOrderCommand;
import com.novashop.order.application.handler.CreateOrderHandler;
import com.novashop.order.application.handler.GetOrderHandler;
import com.novashop.order.application.handler.PayOrderHandler;
import com.novashop.order.application.port.OrderAuthenticator;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.stream.Collectors;

/** 订单 REST 控制器；用户身份只来自经过验证的 JWT。 */
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderAuthenticator authenticator;
    private final CreateOrderHandler createOrderHandler;
    private final GetOrderHandler getOrderHandler;
    private final PayOrderHandler payOrderHandler;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OrderResponse> createOrder(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        String userId = authenticator.authenticate(authorization);
        CreateOrderCommand command = CreateOrderCommand.builder()
                .userId(userId)
                .items(request.getItems().stream()
                        .map(item -> CreateOrderCommand.Item.builder()
                                .skuId(item.getSkuId())
                                .quantity(item.getQuantity())
                                .build())
                        .collect(Collectors.toList()))
                .addressId(request.getAddressId())
                .couponId(request.getCouponId())
                .remark(request.getRemark())
                .idempotencyKey(idempotencyKey)
                .build();
        return ApiResponse.ok(createOrderHandler.handle(command));
    }

    @GetMapping("/{orderId}")
    public ApiResponse<OrderDetailResponse> getOrder(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String orderId) {
        String userId = authenticator.authenticate(authorization);
        return ApiResponse.ok(getOrderHandler.handle(userId, orderId));
    }

    @PostMapping("/{orderId}/pay")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PaymentIntentView> payOrder(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String orderId) {
        String userId = authenticator.authenticate(authorization);
        return ApiResponse.ok(payOrderHandler.handle(PayOrderCommand.builder()
                .orderId(orderId).userId(userId).build()));
    }
}
