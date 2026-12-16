package com.novashop.inventory.infrastructure.persistence;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.inventory.domain.model.Stock;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.model.StockReservationConflictException;
import com.novashop.inventory.domain.model.StockReservationStatus;
import com.novashop.inventory.domain.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** PostgreSQL 库存仓储；条件更新、预占主从表在同一个事务中提交。 */
@Repository
@Profile("docker")
@RequiredArgsConstructor
public class JpaStockRepository implements StockRepository {

    private final StockJpaRepository stockJpa;
    private final StockReservationJpaRepository reservationJpa;
    private final StockReservationItemJpaRepository itemJpa;
    private final TransactionTemplate transactionTemplate;

    @Override
    public Stock save(Stock stock) {
        StockJpaEntity entity = new StockJpaEntity();
        entity.setSkuId(stock.getSkuId());
        entity.setAvailableQuantity(stock.getAvailableQuantity());
        entity.setReservedQuantity(stock.getReservedQuantity());
        stockJpa.save(entity);
        return stock;
    }

    @Override
    public Optional<Stock> findBySkuId(String skuId) {
        return stockJpa.findById(skuId)
                .map(e -> Stock.reconstitute(e.getSkuId(), e.getAvailableQuantity(), e.getReservedQuantity()));
    }

    @Override
    public StockReservation reserve(StockReservation reservation) {
        try {
            return transactionTemplate.execute(status -> reserveInTransaction(reservation));
        } catch (DataIntegrityViolationException ex) {
            // 唯一键冲突事务已回滚；在新事务中读取竞争者已提交的预占记录。
            Optional<StockReservation> committed = transactionTemplate.execute(
                    status -> findReservationByOrderId(reservation.getOrderId()));
            if (committed.isEmpty()) {
                throw ex;
            }
            return resolveReplay(reservation, committed.get());
        }
    }

    private StockReservation reserveInTransaction(StockReservation reservation) {
        Optional<StockReservation> existing = findReservationByOrderId(reservation.getOrderId());
        if (existing.isPresent()) {
            return resolveReplay(reservation, existing.get());
        }

        reservation.getItems().stream()
                .sorted(Comparator.comparing(StockReservation.Item::getSkuId))
                .forEach(item -> {
                    if (stockJpa.reserve(item.getSkuId(), item.getQuantity()) != 1) {
                        throw insufficientStock(item.getSkuId());
                    }
                });

        reservationJpa.saveAndFlush(toEntity(reservation));
        itemJpa.saveAll(reservation.getItems().stream().map(item -> {
            StockReservationItemJpaEntity entity = new StockReservationItemJpaEntity();
            entity.setReservationId(reservation.getReservationId());
            entity.setSkuId(item.getSkuId());
            entity.setQuantity(item.getQuantity());
            return entity;
        }).toList());
        itemJpa.flush();
        return reservation;
    }

    @Override
    public Optional<StockReservation> findReservationByOrderId(String orderId) {
        return reservationJpa.findByOrderId(orderId).map(entity -> {
            List<StockReservation.Item> items = itemJpa.findByReservationIdOrderBySkuId(entity.getReservationId())
                    .stream()
                    .map(item -> new StockReservation.Item(item.getSkuId(), item.getQuantity()))
                    .toList();
            return StockReservation.reconstitute(entity.getReservationId(), entity.getOrderId(), items,
                    entity.getRequestHash(), StockReservationStatus.valueOf(entity.getStatus()),
                    entity.getCreatedAt(), entity.getExpireAt());
        });
    }

    @Override
    public boolean deductByOrderId(String orderId) {
        return transactionTemplate.execute(status -> deductInTransaction(orderId));
    }

    private boolean deductInTransaction(String orderId) {
        Optional<StockReservation> existing = findReservationByOrderId(orderId);
        if (existing.isEmpty()) {
            return false;
        }
        StockReservation reservation = existing.get();
        if (reservation.getStatus() == StockReservationStatus.DEDUCTED) {
            // 幂等：已扣减，直接返回且不改库存。
            return true;
        }
        reservation.getItems().stream()
                .sorted(Comparator.comparing(StockReservation.Item::getSkuId))
                .forEach(item -> {
                    if (stockJpa.deduct(item.getSkuId(), item.getQuantity()) != 1) {
                        // 不应发生：预占存在但 reserved 不足；抛异常回滚整个事务。
                        throw new IllegalStateException(
                                "扣减库存失败，SKU " + item.getSkuId() + " 预占数量不足");
                    }
                });
        reservationJpa.markDeducted(reservation.getReservationId());
        return true;
    }

    private static StockReservation resolveReplay(StockReservation requested, StockReservation existing) {
        if (!existing.hasSameRequest(requested.getRequestHash())) {
            throw new StockReservationConflictException(requested.getOrderId());
        }
        return existing;
    }

    private static BusinessException insufficientStock(String skuId) {
        return new BusinessException(ErrorCode.STOCK_INSUFFICIENT, "SKU " + skuId + " 不存在或库存不足");
    }

    private static StockReservationJpaEntity toEntity(StockReservation reservation) {
        StockReservationJpaEntity entity = new StockReservationJpaEntity();
        entity.setReservationId(reservation.getReservationId());
        entity.setOrderId(reservation.getOrderId());
        entity.setRequestHash(reservation.getRequestHash());
        entity.setStatus(reservation.getStatus().name());
        entity.setCreatedAt(reservation.getCreatedAt());
        entity.setExpireAt(reservation.getExpireAt());
        return entity;
    }
}
