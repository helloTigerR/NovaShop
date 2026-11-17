package com.novashop.order.controller;

import com.novashop.common.context.RequestContext;
import com.novashop.common.web.ApiResponse;
import com.novashop.order.api.dto.CreateOrderRequest;
import com.novashop.order.api.dto.OrderResponse;
import com.novashop.order.application.command.CreateOrderCommand;
import com.novashop.order.application.handler.CreateOrderHandler;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.stream.Collectors;

/**
 * 订单 REST 控制器。对应 contracts/openapi/order.yaml。
 */
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final CreateOrderHandler createOrderHandler;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OrderResponse> createOrder(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {

        String userId = RequestContext.current().getUserId();
        CreateOrderCommand cmd = CreateOrderCommand.builder()
                .userId(userId != null ? userId : "anonymous")
                .items(request.getItems().stream()
                        .map(i -> CreateOrderCommand.Item.builder()
                                .skuId(i.getSkuId())
                                .quantity(i.getQuantity())
                                .build())
                        .collect(Collectors.toList()))
                .addressId(request.getAddressId())
                .couponId(request.getCouponId())
                .remark(request.getRemark())
                .idempotencyKey(idempotencyKey)
                .build();

        return ApiResponse.ok(createOrderHandler.handle(cmd));
    }

    @GetMapping("/{orderId}")
    public ApiResponse<String> getOrder(@PathVariable String orderId) {
        // 骨架：返回占位，完整实现见 application 查询处理器
        return ApiResponse.ok("order:" + orderId);
    }
}
