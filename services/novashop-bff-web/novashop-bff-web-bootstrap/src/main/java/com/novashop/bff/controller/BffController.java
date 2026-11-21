package com.novashop.bff.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.bff.api.dto.HomeView;
import com.novashop.bff.application.handler.HomeQueryHandler;
import com.novashop.bff.application.query.HomeQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * BFF-Web 聚合 REST 控制器。对应 contracts/openapi/bff-web.yaml。
 * 聚合 catalog / cart / order / payment 并裁剪返回前端（docs/02 §5）。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class BffController {

    private final HomeQueryHandler homeQueryHandler;

    @GetMapping("/home")
    public ApiResponse<HomeView> home() {
        return ApiResponse.ok(homeQueryHandler.handle(HomeQuery.builder().userId("anonymous").build()));
    }

    @GetMapping("/products/{productId}")
    public ApiResponse<String> productDetail(@PathVariable String productId) {
        // 骨架：占位，完整实现聚合 catalog 详情 + inventory 库存
        return ApiResponse.ok("product-detail:" + productId);
    }

    @GetMapping("/cart")
    public ApiResponse<String> cart() {
        return ApiResponse.ok("cart");
    }

    @GetMapping("/checkout")
    public ApiResponse<String> checkout() {
        return ApiResponse.ok("checkout");
    }

    @GetMapping("/orders/{orderId}")
    public ApiResponse<String> orderDetail(@PathVariable String orderId) {
        return ApiResponse.ok("order-detail:" + orderId);
    }
}
