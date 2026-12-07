package com.novashop.catalog.application.handler;

import com.novashop.catalog.api.dto.CategoryNode;
import com.novashop.catalog.api.dto.ProductDetail;
import com.novashop.catalog.api.dto.ProductSummary;
import com.novashop.catalog.application.port.ProductCache;
import com.novashop.catalog.application.service.ProductViewMapper;
import com.novashop.catalog.domain.model.Category;
import com.novashop.catalog.domain.repository.CategoryRepository;
import com.novashop.catalog.domain.repository.ProductRepository;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.PageResponse;
import com.novashop.common.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** 商品与类目查询：详情（缓存）/ 分页列表 / 类目树。 */
@Component
@RequiredArgsConstructor
public class ProductQueryHandler {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductCache productCache;

    /**
     * 商品详情：缓存优先，未命中回源并回填。
     *
     * @return 详情与缓存命中标记（用于响应头 X-Cache 与 E2E 断言）
     */
    public DetailResult detail(String productId) {
        Optional<ProductDetail> cached = productCache.get(productId);
        if (cached.isPresent()) {
            return new DetailResult(cached.get(), true);
        }
        ProductDetail detail = productRepository.findById(productId)
                .map(ProductViewMapper::toDetail)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        productCache.put(detail);
        return new DetailResult(detail, false);
    }

    public PageResponse<ProductSummary> list(String categoryId, String status, String keyword,
                                             int page, int size) {
        String effectiveStatus = (status == null || status.isBlank()) ? "ON_SALE" : status;
        int effectivePage = Math.max(page, 1);
        int effectiveSize = Math.min(Math.max(size, 1), 100);
        List<ProductSummary> items = productRepository
                .search(categoryId, effectiveStatus, keyword, effectivePage, effectiveSize)
                .stream().map(ProductViewMapper::toSummary).collect(Collectors.toList());
        long total = productRepository.count(categoryId, effectiveStatus, keyword);
        return PageResponse.of(items, effectivePage, effectiveSize, total);
    }

    /** 类目树：按 parentId 组装，根节点 parentId 为空。 */
    public List<CategoryNode> categoryTree() {
        List<Category> all = categoryRepository.findAll();
        Map<String, CategoryNode> nodes = new LinkedHashMap<>();
        for (Category c : all) {
            nodes.put(c.getCategoryId(), CategoryNode.builder()
                    .categoryId(c.getCategoryId()).name(c.getName()).children(new ArrayList<>()).build());
        }
        List<CategoryNode> roots = new ArrayList<>();
        for (Category c : all) {
            CategoryNode node = nodes.get(c.getCategoryId());
            if (c.getParentId() != null && nodes.containsKey(c.getParentId())) {
                nodes.get(c.getParentId()).getChildren().add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    /** 详情 + 缓存命中标记。 */
    public record DetailResult(ProductDetail detail, boolean cacheHit) {
    }
}
