package com.novashop.search.infrastructure.opensearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.model.SearchCriteria;
import com.novashop.search.domain.model.SearchResult;
import com.novashop.search.domain.repository.SearchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenSearch 检索仓储（docker/prod）。
 * <p>
 * 幂等：upsert 使用外部版本号，旧版本写入返回 409 直接忽略（Kafka 重投/乱序安全）。
 * 降级：查询异常一律转为 {@code degraded=true} 的空结果，不向调用方抛错（契约允许降级）。
 */
@Slf4j
@Repository
@Profile("docker")
@RequiredArgsConstructor
public class OpenSearchSearchRepository implements SearchRepository {

    static final String INDEX = "novashop-products";

    private final OpenSearchClient client;
    private final ObjectMapper objectMapper;

    @Override
    public SearchResult search(SearchCriteria criteria) {
        try {
            JsonNode response = client.search(INDEX, buildQuery(criteria));
            return toResult(response);
        } catch (Exception e) {
            log.warn("opensearch search degraded: keyword={} reason={}", criteria.getKeyword(), e.getMessage());
            return SearchResult.empty(true);
        }
    }

    @Override
    public void upsert(ProductDocument doc) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("productId", doc.getProductId());
        body.put("title", doc.getTitle());
        body.put("categoryId", doc.getCategoryId());
        body.put("categoryName", doc.getCategoryName());
        body.put("priceAmount", doc.getPriceAmount());
        body.put("coverUrl", doc.getCoverUrl());
        body.put("salesCount", doc.getSalesCount());
        body.put("status", doc.getStatus());
        body.put("version", doc.getVersion());
        body.put("indexedAt", doc.getIndexedAt().toString());

        int status = client.indexDocument(INDEX, doc.getProductId(), body.toString(), doc.getVersion());
        if (status == 409) {
            // 旧版本/重复消息：引擎已拒绝，属预期内的幂等丢弃
            log.info("skip stale document: productId={} version={}", doc.getProductId(), doc.getVersion());
        } else if (status >= 400) {
            throw new IllegalStateException("OpenSearch 索引写入失败 HTTP " + status);
        }
    }

    @Override
    public void delete(String productId) {
        int status = client.deleteDocument(INDEX, productId);
        if (status != 200 && status != 404) {
            throw new IllegalStateException("OpenSearch 删除失败 HTTP " + status);
        }
    }

    private String buildQuery(SearchCriteria c) {
        ObjectNode root = objectMapper.createObjectNode();
        putPaging(root, c);

        ObjectNode bool = root.putObject("query").putObject("bool");
        putKeywordClause(bool, c);
        putFilters(bool, c);

        putSort(root, c);
        putSearchAfter(root, c);
        root.putObject("highlight").putObject("fields").putObject("title");
        return root.toString();
    }

    private void putPaging(ObjectNode root, SearchCriteria c) {
        root.put("from", c.getFrom());
        root.put("size", c.getSize());
        root.put("track_total_hits", true);
    }

    private void putKeywordClause(ObjectNode bool, SearchCriteria c) {
        ArrayNode must = bool.putArray("must");
        if (c.getKeyword() == null || c.getKeyword().isBlank()) {
            must.addObject().putObject("match_all");
            return;
        }
        // 标题相关度检索；standard analyzer 对 CJK 按单字切分，支持中文关键词
        must.addObject().putObject("match").putObject("title")
                .put("query", c.getKeyword())
                .put("operator", "and");
    }

    private void putFilters(ObjectNode bool, SearchCriteria c) {
        ArrayNode filter = bool.putArray("filter");
        filter.addObject().putObject("term").put("status", "ON_SALE");
        if (c.getCategoryId() != null && !c.getCategoryId().isBlank()) {
            filter.addObject().putObject("term").put("categoryId", c.getCategoryId());
        }
        putPriceRange(filter, c);
    }

    private void putPriceRange(ArrayNode filter, SearchCriteria c) {
        if (c.getMinPrice() == null && c.getMaxPrice() == null) {
            return;
        }
        ObjectNode range = filter.addObject().putObject("range").putObject("priceAmount");
        if (c.getMinPrice() != null) {
            range.put("gte", c.getMinPrice());
        }
        if (c.getMaxPrice() != null) {
            range.put("lte", c.getMaxPrice());
        }
    }

    private void putSort(ObjectNode root, SearchCriteria c) {
        ArrayNode sort = root.putArray("sort");
        switch (c.getSort() == null ? "relevance" : c.getSort()) {
            case "price_asc" -> sort.addObject().putObject("priceAmount").put("order", "asc");
            case "price_desc" -> sort.addObject().putObject("priceAmount").put("order", "desc");
            case "sales_desc" -> sort.addObject().putObject("salesCount").put("order", "desc");
            case "newest" -> sort.addObject().putObject("indexedAt").put("order", "desc");
            default -> sort.addObject().putObject("_score").put("order", "desc");
        }
        // 稳定的次级排序键，保证分页与 search_after 一致性
        sort.addObject().putObject("productId").put("order", "desc");
    }

    private void putSearchAfter(ObjectNode root, SearchCriteria c) {
        if (c.getSearchAfter() == null || c.getSearchAfter().isBlank()) {
            return;
        }
        ArrayNode after = root.putArray("search_after");
        for (String v : c.getSearchAfter().split(",")) {
            after.add(v);
        }
    }

    private SearchResult toResult(JsonNode response) {
        JsonNode hitsNode = response.path("hits").path("hits");
        List<ProductDocument> hits = new ArrayList<>();
        Map<String, List<String>> highlights = new LinkedHashMap<>();
        String lastSort = null;

        for (JsonNode hit : hitsNode) {
            JsonNode src = hit.path("_source");
            hits.add(new ProductDocument(
                    src.path("productId").asText(),
                    src.path("title").asText(),
                    src.path("categoryId").asText(),
                    src.path("categoryName").asText(null),
                    src.path("priceAmount").asLong(),
                    src.path("coverUrl").asText(null),
                    src.path("salesCount").asInt(),
                    src.path("status").asText(),
                    src.path("version").asLong(),
                    Instant.parse(src.path("indexedAt").asText())));
            if (hit.has("highlight")) {
                List<String> fragments = new ArrayList<>();
                hit.path("highlight").path("title").forEach(f -> fragments.add(f.asText()));
                highlights.put(src.path("productId").asText(), fragments);
            }
            if (hit.has("sort")) {
                lastSort = hit.path("sort").toString().replace("[", "").replace("]", "").replace("\"", "");
            }
        }

        long total = response.path("hits").path("total").path("value").asLong(0);
        return new SearchResult(hits, total, false, lastSort, highlights);
    }
}
