package com.novashop.inventory.infrastructure.repository;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.inventory.domain.model.Stock;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.model.StockReservationConflictException;
import com.novashop.inventory.domain.model.StockReservationStatus;
import com.novashop.inventory.domain.repository.StockRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** local 库存仓储；同步临界区提供与数据库实现一致的原子和幂等语义。 */
@Repository
@Profile("local")
public class InMemoryStockRepository implements StockRepository {

    private final Map<String, Stock> store = new ConcurrentHashMap<>();
    private final Map<String, StockReservation> reservations = new ConcurrentHashMap<>();

    public InMemoryStockRepository() {
        store.put("10001-1", new Stock("10001-1", 1000));
        store.put("10001-2", new Stock("10001-2", 1000));
        store.put("10002-1", new Stock("10002-1", 1000));
    }

    @Override
    public synchronized Stock save(Stock stock) {
        store.put(stock.getSkuId(), stock);
        return stock;
    }

    @Override
    public Optional<Stock> findBySkuId(String skuId) {
        return Optional.ofNullable(store.get(skuId));
    }

    @Override
    public synchronized StockReservation reserve(StockReservation reservation) {
        StockReservation existing = reservations.get(reservation.getOrderId());
        if (existing != null) {
            if (!existing.hasSameRequest(reservation.getRequestHash())) {
                throw new StockReservationConflictException(reservation.getOrderId());
            }
            return existing;
        }

        List<StockReservation.Item> items = reservation.getItems().stream()
                .sorted(Comparator.comparing(StockReservation.Item::getSkuId))
                .toList();
        for (StockReservation.Item item : items) {
            Stock stock = store.get(item.getSkuId());
            if (stock == null || stock.getAvailableQuantity() < item.getQuantity()) {
                throw new BusinessException(ErrorCode.STOCK_INSUFFICIENT,
                        "SKU " + item.getSkuId() + " 不存在或库存不足");
            }
        }
        for (StockReservation.Item item : items) {
            store.get(item.getSkuId()).reserve(item.getQuantity());
        }
        reservations.put(reservation.getOrderId(), reservation);
        return reservation;
    }

    @Override
    public Optional<StockReservation> findReservationByOrderId(String orderId) {
        return Optional.ofNullable(reservations.get(orderId));
    }

    @Override
    public synchronized boolean deductByOrderId(String orderId) {
        StockReservation existing = reservations.get(orderId);
        if (existing == null) {
            return false;
        }
        if (existing.getStatus() == StockReservationStatus.DEDUCTED) {
            // 幂等：已扣减，直接返回且不改库存。
            return true;
        }
        List<StockReservation.Item> items = existing.getItems().stream()
                .sorted(Comparator.comparing(StockReservation.Item::getSkuId))
                .toList();
        for (StockReservation.Item item : items) {
            Stock stock = store.get(item.getSkuId());
            if (stock == null || stock.getReservedQuantity() < item.getQuantity()) {
                // 不应发生：预占存在但 reserved 不足。
                throw new IllegalStateException(
                        "扣减库存失败，SKU " + item.getSkuId() + " 预占数量不足");
            }
        }
        for (StockReservation.Item item : items) {
            store.get(item.getSkuId()).deduct(item.getQuantity());
        }
        reservations.put(orderId, existing.deducted());
        return true;
    }
}
