package com.novashop.catalog.infrastructure.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.catalog.application.port.ProductEventPublisher;
import com.novashop.catalog.domain.model.Product;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 商品变更事件 Outbox 发布器（与商品写入同事务）。
 * 信封遵循 envelope.json；data 遵循 catalog.product.changed.v1.json。
 * 用 Jackson 序列化而非字符串拼接，避免标题含引号/中文标点时破坏 JSON。
 */
@Slf4j
@Component
@Profile("docker")
@RequiredArgsConstructor
public class OutboxProductEventPublisher implements ProductEventPublisher {

    static final String EVENT_TYPE = "novashop.catalog.product.changed.v1";

    private final OutboxEventJpaRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Override
    public void publishProductChanged(Product product, ChangeType changeType) {
        try {
            Instant now = Instant.now();
            String eventId = Ulid.next();

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("productId", product.getProductId());
            data.put("version", product.getVersion());
            data.put("changeType", changeType.name());
            data.put("title", product.getTitle());
            data.put("categoryId", product.getCategoryId());
            data.put("status", product.getStatus().name());
            data.put("minPriceAmount", product.getMinPriceAmount());
            data.put("coverUrl", product.getCoverUrl());
            data.put("salesCount", product.getSalesCount());
            data.put("changedAt", now.toString());

            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("specversion", "1.0");
            envelope.put("id", eventId);
            envelope.put("source", "novashop.catalog");
            envelope.put("type", EVENT_TYPE);
            envelope.put("subject", "products/" + product.getProductId());
            envelope.put("time", now.toString());
            envelope.put("datacontenttype", "application/json");
            envelope.put("traceparent", traceparent());
            envelope.put("data", data);

            OutboxEventJpaEntity event = new OutboxEventJpaEntity();
            event.setEventId(eventId);
            event.setEventType(EVENT_TYPE);
            event.setAggregateId(product.getProductId());
            event.setPayload(objectMapper.writeValueAsString(envelope));
            event.setStatus("NEW");
            event.setRetryCount(0);
            event.setCreatedAt(now);
            outboxRepository.save(event);
            log.info("outbox recorded: type={} productId={} version={} changeType={}",
                    EVENT_TYPE, product.getProductId(), product.getVersion(), changeType);
        } catch (Exception e) {
            throw new IllegalStateException("商品变更事件序列化失败", e);
        }
    }

    private static String traceparent() {
        byte[] trace = new byte[16];
        byte[] span = new byte[8];
        SecureRandom random = new SecureRandom();
        random.nextBytes(trace);
        random.nextBytes(span);
        return "00-" + hex(trace) + "-" + hex(span) + "-01";
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
