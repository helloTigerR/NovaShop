package com.novashop.order.application.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OutboxItem;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** 使用 Jackson 构造符合 CloudEvents 信封和订单事件 schema 的 Outbox 数据。 */
@Component
public class OrderEventFactory {

    public static final String ORDER_CREATED = "novashop.order.order.created.v1";
    public static final String ORDER_CLOSED = "novashop.order.order.closed.v1";
    public static final String ORDER_PAID = "novashop.order.order.paid.v1";

    private static final char[] ULID_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ObjectMapper objectMapper;

    public OrderEventFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public OutboxItem orderCreated(Order order, Instant occurredAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderId", order.getOrderId());
        data.put("userId", order.getUserId());
        data.put("totalAmount", order.getTotalAmount());
        data.put("payableAmount", order.getPayableAmount());
        data.put("currency", order.getCurrency());
        data.put("items", order.getItems().stream().map(item -> {
            Map<String, Object> value = new LinkedHashMap<String, Object>();
            value.put("skuId", item.getSkuId());
            value.put("quantity", item.getQuantity());
            value.put("unitPriceAmount", item.getUnitPriceAmount());
            return value;
        }).collect(Collectors.toList()));
        data.put("expireAt", order.getExpireAt().toString());
        return event(order, ORDER_CREATED, occurredAt, data);
    }

    public OutboxItem orderClosed(Order order, Instant occurredAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderId", order.getOrderId());
        data.put("userId", order.getUserId());
        data.put("reason", order.getCloseReason());
        data.put("closedAt", occurredAt.toString());
        return event(order, ORDER_CLOSED, occurredAt, data);
    }

    public OutboxItem orderPaid(Order order, Instant occurredAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderId", order.getOrderId());
        data.put("userId", order.getUserId());
        data.put("paymentId", order.getPaymentId());
        data.put("payableAmount", order.getPayableAmount());
        data.put("currency", order.getCurrency());
        data.put("paidAt", occurredAt.toString());
        return event(order, ORDER_PAID, occurredAt, data);
    }

    private OutboxItem event(Order order, String eventType, Instant occurredAt, Map<String, Object> data) {
        String eventId = ulid(occurredAt);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("specversion", "1.0");
        envelope.put("id", eventId);
        envelope.put("source", "novashop.order");
        envelope.put("type", eventType);
        envelope.put("subject", "orders/" + order.getOrderId());
        envelope.put("time", occurredAt.toString());
        envelope.put("datacontenttype", "application/json");
        envelope.put("traceparent", traceparent());
        envelope.put("data", data);
        try {
            return new OutboxItem(null, eventId, "order", order.getOrderId(), eventType,
                    objectMapper.writeValueAsString(envelope), occurredAt);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("订单事件序列化失败", e);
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
