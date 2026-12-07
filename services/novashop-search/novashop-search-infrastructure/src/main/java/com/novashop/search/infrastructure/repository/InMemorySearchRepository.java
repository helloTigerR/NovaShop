package com.novashop.search.infrastructure.repository;

import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.model.SearchCriteria;
import com.novashop.search.domain.model.SearchResult;
import com.novashop.search.domain.repository.SearchRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** local profile 内存检索：与 OpenSearch 实现保持一致的过滤/排序/分页语义。 */
@Repository
@Profile("local")
public class InMemorySearchRepository implements SearchRepository {

    private final Map<String, ProductDocument> store = new ConcurrentHashMap<>();

    public InMemorySearchRepository() {
        // 与 catalog 种子数据一致，便于 local 直接验证检索
        upsert(new ProductDocument("10001", "无线降噪耳机", "20002", "耳机", 9950L,
                "https://cdn.novashop.example.com/p/10001-a.jpg", 1234, "ON_SALE", 1, Instant.now()));
        upsert(new ProductDocument("10002", "便携蓝牙音箱", "20003", "音箱", 7990L,
                "https://cdn.novashop.example.com/p/10002-a.jpg", 568, "ON_SALE", 1, Instant.now()));
    }

    @Override
    public SearchResult search(SearchCriteria c) {
        List<ProductDocument> filtered = store.values().stream()
                .filter(d -> "ON_SALE".equals(d.getStatus()))
                .filter(d -> c.getKeyword() == null || c.getKeyword().isBlank()
                        || containsAllChars(d.getTitle(), c.getKeyword()))
                .filter(d -> c.getCategoryId() == null || c.getCategoryId().isBlank()
                        || c.getCategoryId().equals(d.getCategoryId()))
                .filter(d -> c.getMinPrice() == null || d.getPriceAmount() >= c.getMinPrice())
                .filter(d -> c.getMaxPrice() == null || d.getPriceAmount() <= c.getMaxPrice())
                .sorted(comparator(c.getSort()))
                .collect(Collectors.toList());

        int from = Math.min(c.getFrom(), filtered.size());
        int to = Math.min(from + c.getSize(), filtered.size());
        return new SearchResult(new ArrayList<>(filtered.subList(from, to)), filtered.size(),
                false, null, Map.of());
    }

    @Override
    public void upsert(ProductDocument doc) {
        // 与外部版本号语义一致：仅当版本更高时覆盖
        store.compute(doc.getProductId(), (id, existing) ->
                existing == null || doc.getVersion() > existing.getVersion() ? doc : existing);
    }

    @Override
    public void delete(String productId) {
        store.remove(productId);
    }

    private static Comparator<ProductDocument> comparator(String sort) {
        String effective = sort == null ? "relevance" : sort;
        return switch (effective) {
            case "price_asc" -> Comparator.comparingLong(ProductDocument::getPriceAmount);
            case "price_desc" -> Comparator.comparingLong(ProductDocument::getPriceAmount).reversed();
            case "sales_desc" -> Comparator.comparingInt(ProductDocument::getSalesCount).reversed();
            case "newest" -> Comparator.comparing(ProductDocument::getIndexedAt).reversed();
            default -> Comparator.comparing(ProductDocument::getProductId);
        };
    }

    /** 模拟 CJK 单字分词匹配：关键词的每个字符都须出现在标题中。 */
    private static boolean containsAllChars(String title, String keyword) {
        for (char ch : keyword.toCharArray()) {
            if (title.indexOf(ch) < 0) {
                return false;
            }
        }
        return true;
    }
}
