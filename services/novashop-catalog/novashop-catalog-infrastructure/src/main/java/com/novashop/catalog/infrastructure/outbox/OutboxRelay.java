package com.novashop.catalog.infrastructure.outbox;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

/**
 * Outbox 中继：至少一次投递，消费方按信封 id 去重、按 version 丢弃乱序旧消息。
 * 状态 UPDATE 用 TransactionTemplate 显式开事务（@Modifying 必须在事务内）。
 */
@Slf4j
@Component
@Profile("docker")
public class OutboxRelay {

    private static final int BATCH_SIZE = 50;

    private final OutboxEventJpaRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;

    public OutboxRelay(OutboxEventJpaRepository outboxRepository,
                       KafkaTemplate<String, String> kafkaTemplate,
                       PlatformTransactionManager transactionManager) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${novashop.outbox.relay-delay-ms:2000}", initialDelay = 3000)
    public void relay() {
        List<OutboxEventJpaEntity> batch = outboxRepository.findPending(PageRequest.of(0, BATCH_SIZE));
        for (OutboxEventJpaEntity event : batch) {
            publish(event);
        }
    }

    private void publish(OutboxEventJpaEntity event) {
        try {
            // key=productId，保证同商品在单分区内有序（docs/05 §5.2）
            kafkaTemplate.send(event.getEventType(), event.getAggregateId(), event.getPayload()).get();
            transactionTemplate.executeWithoutResult(tx ->
                    outboxRepository.markPublished(event.getId(), Instant.now()));
            log.info("outbox published: id={} type={}", event.getId(), event.getEventType());
        } catch (Exception e) {
            try {
                transactionTemplate.executeWithoutResult(tx -> outboxRepository.markFailed(event.getId()));
            } catch (Exception markError) {
                log.error("outbox markFailed error: id={}", event.getId(), markError);
            }
            log.error("outbox publish failed: id={} type={}", event.getId(), event.getEventType(), e);
        }
    }
}
