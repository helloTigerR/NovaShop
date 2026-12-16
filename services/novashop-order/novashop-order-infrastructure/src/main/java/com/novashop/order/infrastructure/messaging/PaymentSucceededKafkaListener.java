package com.novashop.order.infrastructure.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.order.application.handler.PaymentSucceededHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * 消费 payment.succeeded，推进订单 PAID 并扣减库存。仅 docker 装配；local 上下文不加载。
 * <p>
 * 幂等由 handler 内订单状态守卫（已 PAID 直接返回）保证；扣减/处理异常向上抛出以触发 Kafka 重投。
 */
@Slf4j
@Component
@Profile("docker")
@RequiredArgsConstructor
public class PaymentSucceededKafkaListener {

    static final String TOPIC = "novashop.payment.payment.succeeded.v1";

    private final PaymentSucceededHandler handler;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = TOPIC, groupId = "novashop-order")
    public void onMessage(String payload) throws Exception {
        JsonNode envelope = objectMapper.readTree(payload);
        JsonNode data = envelope.path("data");
        String orderId = data.path("orderId").asText();
        String paymentId = data.path("paymentId").asText();
        Instant paidAt = Instant.parse(data.path("paidAt").asText());
        handler.handle(orderId, paymentId, paidAt);
        log.info("consumed payment.succeeded: orderId={} paymentId={} eventId={}",
                orderId, paymentId, envelope.path("id").asText());
    }
}
