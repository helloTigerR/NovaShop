package com.novashop.cart.controller;

import com.novashop.common.context.RequestContext;
import com.novashop.common.web.ApiResponse;
import com.novashop.cart.api.dto.AddCartItemRequest;
import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.command.AddCartItemCommand;
import com.novashop.cart.application.handler.AddCartItemHandler;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;

/**
 * 购物车 REST 控制器。对应 contracts/openapi/cart.yaml。
 */
@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
public class CartController {

    private final AddCartItemHandler addCartItemHandler;

    @GetMapping("/items")
    public ApiResponse<CartView> getCart() {
        // 骨架：返回空车
        return ApiResponse.ok(CartView.builder().items(Collections.emptyList()).totalCount(0).build());
    }

    @PutMapping("/items")
    public ApiResponse<CartView> addItem(@Valid @RequestBody AddCartItemRequest request) {
        String userId = RequestContext.current().getUserId();
        return ApiResponse.ok(addCartItemHandler.handle(AddCartItemCommand.builder()
                .userId(userId != null ? userId : "anonymous")
                .skuId(request.getSkuId())
                .quantity(request.getQuantity())
                .build()));
    }

    @DeleteMapping("/items")
    public ApiResponse<String> clearCart() {
        return ApiResponse.ok("cleared");
    }
}
