package com.novashop.catalog.infrastructure.repository;

import com.novashop.catalog.domain.model.Product;
import com.novashop.catalog.domain.model.ProductStatus;
import com.novashop.catalog.domain.model.Sku;
import com.novashop.catalog.domain.repository.ProductRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** 商品仓储内存实现，仅 local profile。种子数据与 Flyway V1 保持一致。 */
@Repository
@Profile("local")
public class InMemoryProductRepository implements ProductRepository {

    private final Map<String, Product> store = new ConcurrentHashMap<>();

    @jakarta.annotation.PostConstruct
    void seed() {
        saveSeed(Product.createOnSale("10001", "无线降噪耳机", "20002", "主动降噪，续航 30 小时",
                List.of("https://cdn.novashop.example.com/p/10001-a.jpg"),
                List.of(new Sku("10001-1", Map.of("color", "黑色"), 9950, ProductStatus.ON_SALE),
                        new Sku("10001-2", Map.of("color", "白色"), 10950, ProductStatus.ON_SALE)),
                Instant.parse("2026-11-01T00:00:00Z")));
        saveSeed(Product.createOnSale("10002", "便携蓝牙音箱", "20003", "IPX7 防水，360 度环绕声",
                List.of("https://cdn.novashop.example.com/p/10002-a.jpg"),
                List.of(new Sku("10002-1", Map.of("color", "红色"), 7990, ProductStatus.ON_SALE)),
                Instant.parse("2026-11-01T00:00:00Z")));
    }

    private void saveSeed(Product product) {
        store.put(product.getProductId(), product);
    }

    @Override
    public Product save(Product product) {
        store.put(product.getProductId(), product);
        return product;
    }

    @Override
    public Optional<Product> findById(String productId) {
        return Optional.ofNullable(store.get(productId)).filter(p -> !p.isDeleted());
    }

    @Override
    public List<Product> findBySkuIds(Collection<String> skuIds) {
        if (skuIds == null || skuIds.isEmpty()) {
            return List.of();
        }
        var requestedIds = new HashSet<>(skuIds);
        return store.values().stream()
                .filter(p -> !p.isDeleted())
                .filter(p -> p.getSkus().stream().anyMatch(s -> requestedIds.contains(s.getSkuId())))
                .collect(Collectors.toList());
    }

    @Override
    public List<Product> search(String categoryId, String status, String keyword, int page, int size) {
        List<Product> filtered = store.values().stream()
                .filter(p -> !p.isDeleted())
                .filter(p -> categoryId == null || categoryId.isBlank()
                        || categoryId.equals(p.getCategoryId()))
                .filter(p -> status == null || status.isBlank() || status.equals(p.getStatus().name()))
                .filter(p -> keyword == null || keyword.isBlank() || p.getTitle().contains(keyword))
                .sorted(Comparator.comparing(Product::getCreatedAt).reversed())
                .collect(Collectors.toList());
        int from = Math.min(Math.max(page - 1, 0) * size, filtered.size());
        int to = Math.min(from + size, filtered.size());
        return filtered.subList(from, to);
    }

    @Override
    public long count(String categoryId, String status, String keyword) {
        return store.values().stream()
                .filter(p -> !p.isDeleted())
                .filter(p -> categoryId == null || categoryId.isBlank()
                        || categoryId.equals(p.getCategoryId()))
                .filter(p -> status == null || status.isBlank() || status.equals(p.getStatus().name()))
                .filter(p -> keyword == null || keyword.isBlank() || p.getTitle().contains(keyword))
                .count();
    }
}
