package com.novashop.identity.infrastructure.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Outbox 中继：定时扫描 NEW 事件并投递 Kafka，至少一次语义。
 * 消费方以信封 id（ULID）去重；topic 固定为事件类型名（docs/05 §5.2）。
 */
@Slf4j
@Component
@Profile("docker")
@RequiredArgsConstructor
public class OutboxRelay {

    private static final int BATCH_SIZE = 50;

    private final OutboxEventJpaRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelayString = "${novashop.outbox.relay-delay-ms:2000}", initialDelay = 5000)
    public void relay() {
        List<OutboxEventJpaEntity> batch =
                outboxRepository.findByStatusOrderByIdAsc("NEW", PageRequest.of(0, BATCH_SIZE));
        for (OutboxEventJpaEntity event : batch) {
            publish(event);
        }
    }

    // 单条状态推进为原子 UPDATE，无需跨语句事务；关键事务在写入侧（注册 + outbox 同事务）
    private void publish(OutboxEventJpaEntity event) {
        try {
            kafkaTemplate.send(event.getEventType(), event.getAggregateId(), event.getPayload()).get();
            outboxRepository.markPublished(event.getId(), Instant.now());
            log.info("outbox published: id={} type={}", event.getId(), event.getEventType());
        } catch (Exception e) {
            outboxRepository.markFailed(event.getId());
            log.error("outbox publish failed: id={} type={}", event.getId(), event.getEventType(), e);
        }
    }
}
