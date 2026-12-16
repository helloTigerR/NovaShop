package com.novashop.payment.infrastructure.outbox;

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

/** 至少一次 Outbox 中继，状态 UPDATE 使用显式短事务。topic = event.eventType。 */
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
