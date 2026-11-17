package com.novashop.order.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.common.web.ErrorCode;
import com.novashop.order.api.dto.OrderResponse;
import com.novashop.order.application.command.CreateOrderCommand;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderItem;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderRepository;
import com.novashop.order.domain.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 创建订单命令处理器（Saga 编排骨架）。
 * <p>
 * 完整流程（docs/09 S3）：幂等校验 → catalog gRPC 取价格快照 → 本地事务建单+outbox
 * → inventory gRPC 预占 → 状态机 CREATED→STOCK_RESERVED。
 * <p>
 * 本骨架暂以 mock 价格与跳过库存预占实现可启动链路，后续替换为真实 gRPC 调用。
 */
@Component
@RequiredArgsConstructor
public class CreateOrderHandler {

    private static final String CURRENCY = "CNY";
    private static final long EXPIRE_MINUTES = 30;
    private static final long MOCK_PRICE_AMOUNT = 9950L; // 分，mock 单价
    private static final String EVENT_ORDER_CREATED = "novashop.order.order.created.v1";

    private final OrderRepository orderRepository;
    private final OutboxRepository outboxRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public OrderResponse handle(CreateOrderCommand cmd) {
        // 1. 幂等校验
        orderRepository.findByIdempotencyKey(cmd.getUserId(), cmd.getIdempotencyKey())
                .ifPresent(existing -> {
                    throw new BusinessException(ErrorCode.ORDER_INVALID_STATE, "重复请求，返回已有订单");
                });

        // 2. 构建明细（mock 价格，实际应调用 catalog gRPC BatchGetSkuPrice）
        List<OrderItem> items = cmd.getItems().stream()
                .map(i -> new OrderItem(i.getSkuId(), i.getSkuId(), i.getQuantity(), MOCK_PRICE_AMOUNT))
                .collect(Collectors.toList());

        long payable = items.stream().mapToLong(OrderItem::subtotalAmount).sum();

        // 3. 建单
        String orderId = idGenerator.nextIdString();
        Instant now = clock.now();
        Order order = new Order(orderId, cmd.getUserId(), items, payable, CURRENCY,
                now.plus(EXPIRE_MINUTES, ChronoUnit.MINUTES));

        // 4. 持久化订单 + Outbox（应在同一事务内，骨架简化为顺序调用）
        Order saved = orderRepository.save(order);

        OutboxItem outbox = new OutboxItem(
                null, "order", orderId, EVENT_ORDER_CREATED,
                buildOrderCreatedPayload(saved), now);
        outboxRepository.save(outbox);

        // 5. 库存预占（骨架跳过；完整流程调 inventory gRPC ReserveStock，成功后流转 STOCK_RESERVED）
        // saved.transition(OrderStatus.STOCK_RESERVED);
        // orderRepository.save(saved);

        return OrderResponse.builder()
                .orderId(saved.getOrderId())
                .status(saved.getStatus())
                .totalAmount(saved.getTotalAmount())
                .payableAmount(saved.getPayableAmount())
                .currency(saved.getCurrency())
                .expireAt(saved.getExpireAt())
                .build();
    }

    /** 构造 order.created 事件 JSON（骨架手写，完整实现用 ObjectMapper）。 */
    private String buildOrderCreatedPayload(Order order) {
        return String.format(
                "{\"orderId\":\"%s\",\"userId\":\"%s\",\"payableAmount\":%d,\"currency\":\"%s\",\"expireAt\":\"%s\"}",
                order.getOrderId(), order.getUserId(), order.getPayableAmount(),
                order.getCurrency(), order.getExpireAt());
    }
}
