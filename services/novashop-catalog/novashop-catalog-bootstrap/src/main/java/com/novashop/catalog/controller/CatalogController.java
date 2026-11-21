package com.novashop.catalog.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.catalog.api.dto.ProductCreateRequest;
import com.novashop.catalog.api.dto.ProductSummary;
import com.novashop.catalog.application.command.CreateProductCommand;
import com.novashop.catalog.application.handler.CreateProductHandler;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 商品 REST 控制器。对应 contracts/openapi/catalog.yaml。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CatalogController {

    private final CreateProductHandler createProductHandler;

    @GetMapping("/products")
    public ApiResponse<List<ProductSummary>> listProducts() {
        // 骨架：返回空列表，完整实现见 application 查询处理器
        return ApiResponse.ok(Collections.emptyList());
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ProductSummary> createProduct(@Valid @RequestBody ProductCreateRequest request) {
        CreateProductCommand cmd = CreateProductCommand.builder()
                .title(request.getTitle())
                .categoryId(request.getCategoryId())
                .description(request.getDescription())
                .skus(request.getSkus().stream()
                        .map(s -> CreateProductCommand.SkuSpec.builder()
                                .attributes(s.getAttributes())
                                .priceAmount(s.getPriceAmount())
                                .build())
                        .collect(Collectors.toList()))
                .build();
        return ApiResponse.ok(createProductHandler.handle(cmd));
    }

    @GetMapping("/products/{productId}")
    public ApiResponse<String> getProduct(@PathVariable String productId) {
        // 骨架：返回占位
        return ApiResponse.ok("product:" + productId);
    }

    @GetMapping("/categories")
    public ApiResponse<String> categories() {
        return ApiResponse.ok("categories");
    }
}
