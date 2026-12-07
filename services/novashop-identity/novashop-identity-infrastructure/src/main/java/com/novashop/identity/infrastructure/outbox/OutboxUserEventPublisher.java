package com.novashop.identity.infrastructure.outbox;

import com.novashop.identity.application.port.UserEventPublisher;
import com.novashop.identity.domain.model.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Outbox 事件发布器：与注册业务写入同一事务落库，由 {@link OutboxRelay} 异步投递 Kafka。
 * 信封遵循 contracts/events/schemas/envelope.json（CloudEvents 1.0 子集）。
 */
@Slf4j
@Component
@Profile("docker")
@RequiredArgsConstructor
public class OutboxUserEventPublisher implements UserEventPublisher {

    static final String EVENT_TYPE = "novashop.identity.user.registered.v1";

    private final OutboxEventJpaRepository outboxRepository;

    @Override
    public void publishUserRegistered(User user) {
        Instant now = Instant.now();
        String eventId = Ulid.next();
        String payload = """
                {
                  "specversion": "1.0",
                  "id": "%s",
                  "source": "novashop.identity",
                  "type": "%s",
                  "subject": "users/%s",
                  "time": "%s",
                  "datacontenttype": "application/json",
                  "traceparent": "%s",
                  "data": {
                    "userId": "%s",
                    "username": "%s",
                    "phone": "%s",
                    "registeredAt": "%s"
                  }
                }
                """.formatted(eventId, EVENT_TYPE, user.getUserId(), now, traceparent(),
                user.getUserId(), user.getUsername(), maskPhone(user.getPhone()), user.getCreatedAt());

        OutboxEventJpaEntity event = new OutboxEventJpaEntity();
        event.setEventId(eventId);
        event.setEventType(EVENT_TYPE);
        event.setAggregateId(user.getUserId());
        event.setPayload(payload);
        event.setStatus("NEW");
        event.setRetryCount(0);
        event.setCreatedAt(now);
        outboxRepository.save(event);
        log.info("outbox recorded: type={} aggregateId={} eventId={}", EVENT_TYPE, user.getUserId(), eventId);
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() != 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private static String traceparent() {
        // 未接入 OTel 前生成合规的 W3C traceparent，保证异步链路透传字段非空（M4 替换为真实 traceId）
        byte[] trace = new byte[16];
        byte[] span = new byte[8];
        new java.security.SecureRandom().nextBytes(trace);
        new java.security.SecureRandom().nextBytes(span);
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
