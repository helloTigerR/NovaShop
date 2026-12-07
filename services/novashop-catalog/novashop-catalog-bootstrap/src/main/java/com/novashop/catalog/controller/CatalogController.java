package com.novashop.catalog.controller;

import com.novashop.catalog.api.dto.CategoryNode;
import com.novashop.catalog.api.dto.ProductCreateRequest;
import com.novashop.catalog.api.dto.ProductDetail;
import com.novashop.catalog.api.dto.ProductSummary;
import com.novashop.catalog.api.dto.ProductUpdateRequest;
import com.novashop.catalog.application.command.CreateProductCommand;
import com.novashop.catalog.application.command.UpdateProductCommand;
import com.novashop.catalog.application.handler.CreateProductHandler;
import com.novashop.catalog.application.handler.DeleteProductHandler;
import com.novashop.catalog.application.handler.ProductQueryHandler;
import com.novashop.catalog.application.handler.UpdateProductHandler;
import com.novashop.common.web.ApiResponse;
import com.novashop.common.web.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

/** 商品 REST 控制器，逐端点对应 contracts/openapi/catalog.yaml。 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CatalogController {

    private final CreateProductHandler createProductHandler;
    private final UpdateProductHandler updateProductHandler;
    private final DeleteProductHandler deleteProductHandler;
    private final ProductQueryHandler productQueryHandler;

    @GetMapping("/products")
    public ResponseEntity<PageResponse<ProductSummary>> listProducts(
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        // 契约要求列表响应带强缓存头（CDN/网关缓存 60s）
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=60")
                .body(productQueryHandler.list(categoryId, status, keyword, page, size));
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ProductSummary> createProduct(@Valid @RequestBody ProductCreateRequest request) {
        CreateProductCommand cmd = CreateProductCommand.builder()
                .title(request.getTitle())
                .categoryId(request.getCategoryId())
                .description(request.getDescription())
                .coverUrls(request.getCoverUrls())
                .skus(toSpecs(request.getSkus()))
                .build();
        return ApiResponse.ok(createProductHandler.handle(cmd));
    }

    @GetMapping("/products/{productId}")
    public ResponseEntity<ApiResponse<ProductDetail>> getProduct(@PathVariable String productId) {
        ProductQueryHandler.DetailResult result = productQueryHandler.detail(productId);
        // X-Cache 便于观测缓存命中（TC-02 二次请求须命中缓存）
        return ResponseEntity.ok()
                .header("X-Cache", result.cacheHit() ? "HIT" : "MISS")
                .body(ApiResponse.ok(result.detail()));
    }

    @PutMapping("/products/{productId}")
    public ApiResponse<ProductDetail> updateProduct(@PathVariable String productId,
                                                    @Valid @RequestBody ProductUpdateRequest request) {
        UpdateProductCommand cmd = UpdateProductCommand.builder()
                .productId(productId)
                .title(request.getTitle())
                .categoryId(request.getCategoryId())
                .description(request.getDescription())
                .coverUrls(request.getCoverUrls())
                .skus(toSpecs(request.getSkus()))
                .version(request.getVersion())
                .build();
        return ApiResponse.ok(updateProductHandler.handle(cmd));
    }

    @DeleteMapping("/products/{productId}")
    public ResponseEntity<Void> deleteProduct(@PathVariable String productId) {
        deleteProductHandler.handle(productId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<List<CategoryNode>>> listCategories() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=300")
                .body(ApiResponse.ok(productQueryHandler.categoryTree()));
    }

    private static List<CreateProductCommand.SkuSpec> toSpecs(List<ProductCreateRequest.SkuCreate> skus) {
        return skus.stream()
                .map(s -> CreateProductCommand.SkuSpec.builder()
                        .attributes(s.getAttributes())
                        .priceAmount(s.getPriceAmount())
                        .build())
                .collect(Collectors.toList());
    }
}
