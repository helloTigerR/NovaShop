package com.novashop.payment.application.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** 使用 Jackson 构造符合 CloudEvents 信封与 payment.succeeded schema 的 Outbox 数据。 */
@Component
public class PaymentEventFactory {

    public static final String PAYMENT_SUCCEEDED = "novashop.payment.payment.succeeded.v1";
    public static final String SOURCE = "novashop.payment";

    private static final char[] ULID_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ObjectMapper objectMapper;

    public PaymentEventFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public OutboxItem paymentSucceeded(Payment payment, Instant occurredAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("paymentId", payment.getPaymentId());
        data.put("orderId", payment.getOrderId());
        data.put("userId", payment.getUserId());
        data.put("amount", payment.getAmount());
        data.put("currency", payment.getCurrency());
        data.put("channel", payment.getChannel());
        data.put("channelTxnId", payment.getChannelTxnId());
        data.put("paidAt", payment.getSucceededAt() != null
                ? payment.getSucceededAt().toString() : occurredAt.toString());
        return event(payment, PAYMENT_SUCCEEDED, occurredAt, data);
    }

    private OutboxItem event(Payment payment, String eventType, Instant occurredAt, Map<String, Object> data) {
        String eventId = ulid(occurredAt);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("specversion", "1.0");
        envelope.put("id", eventId);
        envelope.put("source", SOURCE);
        envelope.put("type", eventType);
        envelope.put("subject", "payments/" + payment.getPaymentId());
        envelope.put("time", occurredAt.toString());
        envelope.put("datacontenttype", "application/json");
        envelope.put("traceparent", traceparent());
        envelope.put("data", data);
        try {
            return new OutboxItem(null, eventId, "payment", payment.getPaymentId(), eventType,
                    objectMapper.writeValueAsString(envelope), occurredAt);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("支付事件序列化失败", e);
        }
    }

    private static String traceparent() {
        byte[] trace = new byte[16];
        byte[] span = new byte[8];
        RANDOM.nextBytes(trace);
        RANDOM.nextBytes(span);
        return "00-" + hex(trace) + "-" + hex(span) + "-01";
    }

    private static String ulid(Instant now) {
        StringBuilder out = new StringBuilder(26);
        long time = now.toEpochMilli();
        char[] timeChars = new char[10];
        for (int i = 9; i >= 0; i--) {
            timeChars[i] = ULID_ALPHABET[(int) (time & 0x1F)];
            time >>>= 5;
        }
        out.append(timeChars);
        byte[] random = new byte[10];
        RANDOM.nextBytes(random);
        int bitBuffer = 0;
        int bitCount = 0;
        int index = 0;
        for (int i = 0; i < 16; i++) {
            while (bitCount < 5) {
                bitBuffer = (bitBuffer << 8) | (random[index++] & 0xFF);
                bitCount += 8;
            }
            bitCount -= 5;
            out.append(ULID_ALPHABET[(bitBuffer >>> bitCount) & 0x1F]);
        }
        return out.toString();
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value >> 4) & 0xF, 16));
            result.append(Character.forDigit(value & 0xF, 16));
        }
        return result.toString();
    }
}
