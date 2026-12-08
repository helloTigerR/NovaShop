package com.novashop.inventory.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.inventory.application.command.ReserveStockCommand;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 批量预占库存命令处理器。 */
@Component
@RequiredArgsConstructor
public class ReserveStockHandler {

    private static final long DEFAULT_EXPIRE_SECONDS = 1800;

    private final StockRepository stockRepository;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public StockReservation handle(ReserveStockCommand cmd) {
        if (cmd == null || cmd.getOrderId() == null || cmd.getOrderId().isBlank()) {
            throw new IllegalArgumentException("orderId 不能为空");
        }
        List<StockReservation.Item> items = normalize(cmd.getItems());
        long expireSeconds = cmd.getExpireSeconds() == 0 ? DEFAULT_EXPIRE_SECONDS : cmd.getExpireSeconds();
        if (expireSeconds < 0) {
            throw new IllegalArgumentException("expireSeconds 不能为负数");
        }

        Instant createdAt = clock.now();
        Instant expireAt;
        try {
            expireAt = createdAt.plusSeconds(expireSeconds);
        } catch (DateTimeException | ArithmeticException ex) {
            throw new IllegalArgumentException("expireSeconds 超出有效范围", ex);
        }
        StockReservation reservation = new StockReservation(idGenerator.nextIdString(), cmd.getOrderId(), items,
                requestHash(items), createdAt, expireAt);
        return stockRepository.reserve(reservation);
    }

    private static List<StockReservation.Item> normalize(List<ReserveStockCommand.Item> requestedItems) {
        if (requestedItems == null || requestedItems.isEmpty()) {
            throw new IllegalArgumentException("预占明细不能为空");
        }
        Map<String, Integer> quantities = new TreeMap<>();
        for (ReserveStockCommand.Item item : requestedItems) {
            if (item == null || item.getSkuId() == null || item.getSkuId().isBlank()) {
                throw new IllegalArgumentException("skuId 不能为空");
            }
            if (item.getQuantity() <= 0) {
                throw new IllegalArgumentException("预占数量必须大于 0");
            }
            try {
                quantities.merge(item.getSkuId(), item.getQuantity(), Math::addExact);
            } catch (ArithmeticException ex) {
                throw new IllegalArgumentException("同一 SKU 的预占数量超出上限", ex);
            }
        }
        return quantities.entrySet().stream()
                .map(e -> new StockReservation.Item(e.getKey(), e.getValue()))
                .toList();
    }

    private static String requestHash(List<StockReservation.Item> items) {
        // 过期时间不属于幂等身份，允许 Saga 使用剩余秒数恢复丢失的响应。
        StringBuilder canonical = new StringBuilder();
        items.forEach(item -> canonical.append(item.getSkuId().length()).append(':')
                .append(item.getSkuId()).append('=').append(item.getQuantity()).append(';'));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }
}
