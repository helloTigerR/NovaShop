package com.novashop.search.infrastructure.opensearch;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 索引初始化：不存在则创建（含 mapping）。
 * 容器启动时 OpenSearch 可能尚未完全就绪，做有限次退避重试；
 * 失败不阻断服务启动——后续消费/查询仍会触发降级或重试。
 */
@Slf4j
@Component
@Profile("docker")
@RequiredArgsConstructor
public class IndexInitializer {

    private final OpenSearchClient client;

    private static final String MAPPING = """
            {
              "settings": { "number_of_shards": 1, "number_of_replicas": 0 },
              "mappings": {
                "properties": {
                  "productId":    { "type": "keyword" },
                  "title":        { "type": "text" },
                  "categoryId":   { "type": "keyword" },
                  "categoryName": { "type": "keyword" },
                  "priceAmount":  { "type": "long" },
                  "coverUrl":     { "type": "keyword", "index": false },
                  "salesCount":   { "type": "integer" },
                  "status":       { "type": "keyword" },
                  "version":      { "type": "long" },
                  "indexedAt":    { "type": "date" }
                }
              }
            }
            """;

    @PostConstruct
    public void init() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            try {
                if (client.indexExists(OpenSearchSearchRepository.INDEX)) {
                    log.info("opensearch index exists: {}", OpenSearchSearchRepository.INDEX);
                    return;
                }
                client.createIndex(OpenSearchSearchRepository.INDEX, MAPPING);
                log.info("opensearch index created: {}", OpenSearchSearchRepository.INDEX);
                return;
            } catch (Exception e) {
                log.warn("opensearch index init attempt {}/10 failed: {}", attempt, e.getMessage());
                try {
                    Thread.sleep(3000L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        log.error("opensearch index init gave up; search will run in degraded mode until index exists");
    }
}
