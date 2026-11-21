package com.novashop.search.infrastructure.repository;

import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.repository.SearchRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** 检索仓储内存实现（骨架阶段）。完整实现基于 OpenSearch，见 docs/06 §6。 */
@Repository
public class InMemorySearchRepository implements SearchRepository {

    private final Map<String, ProductDocument> store = new ConcurrentHashMap<>();

    public InMemorySearchRepository() {
        // 预载 mock 文档，便于骨架验证检索链路
        save(new ProductDocument("10001", "无线降噪耳机", 9950L, "ON_SALE", Instant.now()));
        save(new ProductDocument("10002", "机械键盘", 39900L, "ON_SALE", Instant.now()));
    }

    @Override
    public List<ProductDocument> search(String keyword, int page, int size) {
        return store.values().stream()
                .filter(d -> keyword == null || keyword.isBlank() || d.getTitle().contains(keyword))
                .skip((long) (page - 1) * size)
                .limit(size)
                .collect(Collectors.toList());
    }

    @Override
    public void save(ProductDocument doc) {
        store.put(doc.getProductId(), doc);
    }
}
