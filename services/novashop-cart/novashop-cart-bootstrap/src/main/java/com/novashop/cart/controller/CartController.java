package com.novashop.cart.controller;

import com.novashop.cart.api.dto.AddCartItemRequest;
import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.api.dto.SelectCartItemsRequest;
import com.novashop.cart.api.dto.UpdateCartItemRequest;
import com.novashop.cart.application.command.AddCartItemCommand;
import com.novashop.cart.application.handler.AddCartItemHandler;
import com.novashop.cart.application.handler.CartCommandHandler;
import com.novashop.cart.application.handler.CartQueryHandler;
import com.novashop.cart.application.port.CartAuthenticator;
import com.novashop.common.web.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 购物车 REST 控制器；身份只来自经过验证的 JWT，不信任 X-User-Id。 */
@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartAuthenticator authenticator;
    private final AddCartItemHandler addCartItemHandler;
    private final CartQueryHandler cartQueryHandler;
    private final CartCommandHandler cartCommandHandler;

    @GetMapping("/items")
    public ApiResponse<CartView> getCart(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ApiResponse.ok(cartQueryHandler.get(authenticator.authenticate(authorization)));
    }

    @PutMapping("/items")
    public ApiResponse<CartView> addItem(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody AddCartItemRequest request) {
        return ApiResponse.ok(addCartItemHandler.handle(AddCartItemCommand.builder()
                .userId(authenticator.authenticate(authorization))
                .skuId(request.getSkuId())
                .quantity(request.getQuantity())
                .selected(request.getSelected())
                .idempotencyKey(idempotencyKey)
                .build()));
    }

    @PatchMapping("/items/{skuId}")
    public ApiResponse<CartView> updateItem(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String skuId,
            @Valid @RequestBody UpdateCartItemRequest request) {
        return ApiResponse.ok(cartCommandHandler.update(authenticator.authenticate(authorization),
                skuId, request.getQuantity(), request.getSelected()));
    }

    @PostMapping("/items/select")
    public ApiResponse<CartView> selectItems(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody SelectCartItemsRequest request) {
        return ApiResponse.ok(cartCommandHandler.select(authenticator.authenticate(authorization),
                request.getSkuIds(), request.getSelected()));
    }

    @DeleteMapping("/items/{skuId}")
    public ResponseEntity<Void> deleteItem(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String skuId) {
        cartCommandHandler.deleteItem(authenticator.authenticate(authorization), skuId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/items")
    public ResponseEntity<Void> clearCart(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        cartCommandHandler.clear(authenticator.authenticate(authorization));
        return ResponseEntity.noContent().build();
    }
}
