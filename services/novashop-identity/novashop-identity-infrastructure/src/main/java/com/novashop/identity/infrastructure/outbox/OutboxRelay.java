package com.novashop.identity.infrastructure.outbox;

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
 * Outbox 中继：定时扫描待投递事件并发送 Kafka，至少一次语义。
 * 消费方以信封 id（ULID）去重；topic 固定为事件类型名（docs/05 §5.2）。
 * <p>
 * 事务说明：{@code @Modifying} 的状态 UPDATE 必须在事务内执行，否则抛
 * {@code InvalidDataAccessApiUsageException: Executing an update/delete query}，
 * 表现为事件已发 Kafka 但状态永远停在 NEW、每轮重复投递。
 * 这里用 {@link TransactionTemplate} 对单条事件显式开事务——既避免同类自调用导致
 * {@code @Transactional} 代理失效，也避免整批共享长事务。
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

    @Scheduled(fixedDelayString = "${novashop.outbox.relay-delay-ms:2000}", initialDelay = 5000)
    public void relay() {
        List<OutboxEventJpaEntity> batch = outboxRepository.findPending(PageRequest.of(0, BATCH_SIZE));
        for (OutboxEventJpaEntity event : batch) {
            publish(event);
        }
    }

    private void publish(OutboxEventJpaEntity event) {
        try {
            // 同步等待 broker ack，确认后再推进状态
            kafkaTemplate.send(event.getEventType(), event.getAggregateId(), event.getPayload()).get();
            transactionTemplate.executeWithoutResult(tx -> {
                outboxRepository.markPublished(event.getId(), Instant.now());
            });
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
