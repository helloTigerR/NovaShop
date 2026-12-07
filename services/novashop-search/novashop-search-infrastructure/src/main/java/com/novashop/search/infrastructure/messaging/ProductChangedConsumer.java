package com.novashop.search.infrastructure.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.repository.SearchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * 商品变更事件消费者：catalog → search 索引同步（CDC 的 Outbox 形态）。
 * <p>
 * 幂等与乱序：写入走外部版本号，旧版本被引擎拒绝，因此 at-least-once 投递安全。
 * 消费去重：信封 id（ULID）可用于审计，实际幂等由版本号保证。
 * 单条坏消息不阻塞分区：捕获异常并记录，避免 poison message 卡死消费。
 */
@Slf4j
@Component
@Profile("docker")
@RequiredArgsConstructor
public class ProductChangedConsumer {

    private final SearchRepository searchRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "novashop.catalog.product.changed.v1", groupId = "novashop-search")
    public void onMessage(String payload) {
        try {
            JsonNode envelope = objectMapper.readTree(payload);
            JsonNode data = envelope.path("data");
            String productId = data.path("productId").asText();
            String changeType = data.path("changeType").asText();

            if ("DELETED".equals(changeType)) {
                searchRepository.delete(productId);
                log.info("index deleted: productId={} eventId={}", productId, envelope.path("id").asText());
                return;
            }

            ProductDocument doc = new ProductDocument(
                    productId,
                    data.path("title").asText(),
                    data.path("categoryId").asText(),
                    null,
                    data.path("minPriceAmount").asLong(),
                    data.path("coverUrl").asText(null),
                    data.path("salesCount").asInt(),
                    data.path("status").asText(),
                    data.path("version").asLong(),
                    Instant.now());
            searchRepository.upsert(doc);
            log.info("index upserted: productId={} version={} changeType={}",
                    productId, doc.getVersion(), changeType);
        } catch (Exception e) {
            // 记录并继续，避免单条异常消息阻塞整个分区
            log.error("consume product.changed failed: {}", e.getMessage(), e);
        }
    }
}
