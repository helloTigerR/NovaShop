package com.novashop.order.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.order.api.dto.OrderResponse;
import com.novashop.order.application.command.CreateOrderCommand;
import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.exception.IdempotencyConflictException;
import com.novashop.order.application.exception.StockInsufficientException;
import com.novashop.order.application.port.CatalogPricingPort;
import com.novashop.order.application.port.InventoryReservationPort;
import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.application.service.OrderEventFactory;
import com.novashop.order.application.service.OrderViewMapper;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderItem;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderAlreadyExistsException;
import com.novashop.order.domain.repository.OrderRepository;
import com.novashop.order.domain.repository.OrderVersionConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** 创建订单 Saga：真实取价、短事务建单、批量幂等预占和状态推进。 */
@Component
@RequiredArgsConstructor
public class CreateOrderHandler {

    private static final String CURRENCY = "CNY";
    private static final long EXPIRE_MINUTES = 30L;
    private static final String ON_SALE = "ON_SALE";
    private static final String STOCK_INSUFFICIENT = "STOCK_INSUFFICIENT";

    private final OrderRepository orderRepository;
    private final OrderTransactionPort orderTransactions;
    private final CatalogPricingPort catalogPricing;
    private final InventoryReservationPort inventoryReservation;
    private final OrderEventFactory eventFactory;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public OrderResponse handle(CreateOrderCommand cmd) {
        validate(cmd);
        List<CreateOrderCommand.Item> normalized = normalize(cmd.getItems());
        String requestHash = requestHash(cmd, normalized);

        Optional<Order> existing = orderRepository.findByIdempotencyKey(
                cmd.getUserId(), cmd.getIdempotencyKey());
        if (existing.isPresent()) {
            return resume(existing.get(), requestHash);
        }

        List<OrderItem> items = pricedItems(normalized);
        Instant now = clock.now();
        Order order;
        try {
            order = new Order(idGenerator.nextIdString(), cmd.getUserId(), items,
                    cmd.getIdempotencyKey(), requestHash, cmd.getAddressId(), cmd.getRemark(),
                    CURRENCY, now, now.plus(EXPIRE_MINUTES, ChronoUnit.MINUTES));
        } catch (ArithmeticException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "订单金额超出支持范围");
        }

        OutboxItem createdEvent = eventFactory.orderCreated(order, now);
        try {
            order = orderTransactions.create(order, createdEvent);
        } catch (OrderAlreadyExistsException e) {
            Order first = orderRepository.findByIdempotencyKey(cmd.getUserId(), cmd.getIdempotencyKey())
                    .orElseThrow(() -> new BusinessException(ErrorCode.SERVICE_UNAVAILABLE,
                            "订单创建结果暂不可读，请稍后重试"));
            return resume(first, requestHash);
        }
        return reserve(order);
    }

    private OrderResponse resume(Order order, String requestHash) {
        if (!order.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException();
        }
        if (order.getStatus() == OrderStatus.CREATED) {
            return reserve(order);
        }
        if (order.getStatus() == OrderStatus.CLOSED
                && STOCK_INSUFFICIENT.equals(order.getCloseReason())) {
            throw new BusinessException(ErrorCode.STOCK_INSUFFICIENT);
        }
        return OrderViewMapper.toResponse(order);
    }

    private OrderResponse reserve(Order order) {
        InventoryReservationPort.Reservation reservation;
        try {
            long expireSeconds = Math.max(1L,
                    ChronoUnit.SECONDS.between(clock.now(), order.getExpireAt()));
            reservation = inventoryReservation.reserve(new InventoryReservationPort.ReserveCommand(
                    order.getOrderId(), order.getIdempotencyKey(), expireSeconds,
                    order.getItems().stream()
                            .map(item -> new InventoryReservationPort.Item(item.getSkuId(), item.getQuantity()))
                            .collect(Collectors.toList())));
        } catch (StockInsufficientException e) {
            order.close(STOCK_INSUFFICIENT);
            Instant closedAt = clock.now();
            try {
                orderTransactions.closeForInsufficientStock(order, eventFactory.orderClosed(order, closedAt));
            } catch (OrderVersionConflictException conflict) {
                Order current = orderRepository.findById(order.getOrderId())
                        .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
                if (current.getStatus() == OrderStatus.CLOSED
                        && STOCK_INSUFFICIENT.equals(current.getCloseReason())) {
                    throw new BusinessException(ErrorCode.STOCK_INSUFFICIENT);
                }
                throw new BusinessException(ErrorCode.ORDER_INVALID_STATE, "订单状态已变化，无法按库存不足关单");
            }
            throw new BusinessException(ErrorCode.STOCK_INSUFFICIENT);
        } catch (DownstreamUnavailableException e) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE,
                    "库存预占结果未知，订单保留为 CREATED，请使用原幂等键重试");
        }

        try {
            order.markStockReserved(reservation.reservationId());
            return OrderViewMapper.toResponse(orderTransactions.markStockReserved(order));
        } catch (OrderVersionConflictException e) {
            Order current = orderRepository.findById(order.getOrderId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.SERVICE_UNAVAILABLE));
            if (current.getStatus() == OrderStatus.STOCK_RESERVED
                    && reservation.reservationId().equals(current.getReservationId())) {
                return OrderViewMapper.toResponse(current);
            }
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "订单状态推进冲突，请稍后重试");
        }
    }

    private List<OrderItem> pricedItems(List<CreateOrderCommand.Item> normalized) {
        List<CatalogPricingPort.SkuPrice> prices;
        try {
            prices = catalogPricing.getPrices(normalized.stream()
                    .map(CreateOrderCommand.Item::getSkuId).collect(Collectors.toList()));
        } catch (DownstreamUnavailableException e) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "商品定价服务暂不可用");
        }

        Map<String, CatalogPricingPort.SkuPrice> bySku = new HashMap<>();
        for (CatalogPricingPort.SkuPrice price : prices) {
            if (bySku.put(price.skuId(), price) != null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "catalog 返回了重复 SKU");
            }
        }
        List<OrderItem> result = new ArrayList<>();
        for (CreateOrderCommand.Item item : normalized) {
            CatalogPricingPort.SkuPrice price = bySku.get(item.getSkuId());
            if (price == null || !ON_SALE.equals(price.status()) || !CURRENCY.equals(price.currency())
                    || price.skuName() == null || price.skuName().isBlank() || price.priceAmount() < 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST,
                        "SKU 不存在、不可售或价格快照无效: " + item.getSkuId());
            }
            result.add(new OrderItem(item.getSkuId(), price.skuName(), item.getQuantity(), price.priceAmount()));
        }
        return result;
    }

    static List<CreateOrderCommand.Item> normalize(List<CreateOrderCommand.Item> source) {
        TreeMap<String, Integer> merged = new TreeMap<>();
        try {
            for (CreateOrderCommand.Item item : source) {
                if (item == null || item.getSkuId() == null || item.getSkuId().isBlank()
                        || item.getQuantity() < 1) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "订单明细无效");
                }
                merged.merge(item.getSkuId(), item.getQuantity(), Math::addExact);
            }
        } catch (ArithmeticException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "SKU 数量超出支持范围");
        }
        return merged.entrySet().stream()
                .map(entry -> CreateOrderCommand.Item.builder()
                        .skuId(entry.getKey()).quantity(entry.getValue()).build())
                .collect(Collectors.toList());
    }

    static String requestHash(CreateOrderCommand cmd, List<CreateOrderCommand.Item> normalized) {
        StringBuilder canonical = new StringBuilder();
        appendField(canonical, cmd.getAddressId());
        appendField(canonical, cmd.getRemark());
        for (CreateOrderCommand.Item item : normalized) {
            appendField(canonical, item.getSkuId());
            canonical.append(item.getQuantity()).append(';');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static void appendField(StringBuilder target, String value) {
        if (value == null) {
            target.append("-1:");
        } else {
            target.append(value.length()).append(':').append(value);
        }
        target.append('|');
    }

    private static void validate(CreateOrderCommand cmd) {
        if (cmd.getUserId() == null || cmd.getUserId().isBlank()
                || cmd.getIdempotencyKey() == null || cmd.getIdempotencyKey().isBlank()
                || cmd.getIdempotencyKey().length() > 64
                || cmd.getItems() == null || cmd.getItems().isEmpty()
                || cmd.getAddressId() == null || cmd.getAddressId().isBlank()
                || (cmd.getRemark() != null && cmd.getRemark().length() > 256)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST);
        }
        if (cmd.getCouponId() != null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前下单不支持 couponId");
        }
    }
}
