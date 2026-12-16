package com.novashop.inventory.infrastructure.repository;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.model.StockReservationConflictException;
import com.novashop.inventory.domain.model.StockReservationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryStockRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

    private InMemoryStockRepository repository;

    @BeforeEach
    void setUp() {
        repository = new InMemoryStockRepository();
    }

    @Test
    void reservesWholeBatchAndDoesNotDeductOnReplay() {
        StockReservation original = reservation("reservation-1", "order-1", "hash-1", List.of(
                new StockReservation.Item("10001-1", 2),
                new StockReservation.Item("10001-2", 3)));
        repository.reserve(original);

        StockReservation replay = reservation("reservation-2", "order-1", "hash-1", List.of(
                new StockReservation.Item("10001-2", 3),
                new StockReservation.Item("10001-1", 2)));
        StockReservation result = repository.reserve(replay);

        assertSame(original, result);
        assertEquals(998, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        assertEquals(997, repository.findBySkuId("10001-2").orElseThrow().getAvailableQuantity());
        assertEquals(2, repository.findBySkuId("10001-1").orElseThrow().getReservedQuantity());
        assertEquals(3, repository.findBySkuId("10001-2").orElseThrow().getReservedQuantity());
    }

    @Test
    void differentRequestHashConflictsWithoutSideEffects() {
        repository.reserve(reservation("reservation-1", "order-1", "hash-1",
                List.of(new StockReservation.Item("10001-1", 2))));

        assertThrows(StockReservationConflictException.class, () -> repository.reserve(
                reservation("reservation-2", "order-1", "hash-2",
                        List.of(new StockReservation.Item("10001-1", 3)))));

        assertEquals(998, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        assertEquals("reservation-1", repository.findReservationByOrderId("order-1").orElseThrow().getReservationId());
    }

    @Test
    void missingSkuRollsBackEarlierItemsAndReservation() {
        BusinessException exception = assertThrows(BusinessException.class, () -> repository.reserve(
                reservation("reservation-1", "order-1", "hash-1", List.of(
                        new StockReservation.Item("10001-1", 2),
                        new StockReservation.Item("missing", 1)))));

        assertEquals(ErrorCode.STOCK_INSUFFICIENT, exception.getErrorCode());
        assertEquals(1000, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        assertTrue(repository.findReservationByOrderId("order-1").isEmpty());
    }

    @Test
    void insufficientSkuRollsBackWholeBatch() {
        BusinessException exception = assertThrows(BusinessException.class, () -> repository.reserve(
                reservation("reservation-1", "order-1", "hash-1", List.of(
                        new StockReservation.Item("10001-1", 2),
                        new StockReservation.Item("10001-2", 1001)))));

        assertEquals(ErrorCode.STOCK_INSUFFICIENT, exception.getErrorCode());
        assertEquals(1000, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        assertEquals(1000, repository.findBySkuId("10001-2").orElseThrow().getAvailableQuantity());
        assertTrue(repository.findReservationByOrderId("order-1").isEmpty());
    }

    @Test
    void deductsReservedStockAndIsIdempotentOnReplay() {
        repository.reserve(reservation("reservation-1", "order-1", "hash-1", List.of(
                new StockReservation.Item("10001-1", 2),
                new StockReservation.Item("10001-2", 3))));

        boolean first = repository.deductByOrderId("order-1");
        boolean replay = repository.deductByOrderId("order-1");

        assertTrue(first);
        assertTrue(replay);
        // 扣减只减 reserved，available 保持预占后的值；重复调用不重复扣减。
        assertEquals(998, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        assertEquals(0, repository.findBySkuId("10001-1").orElseThrow().getReservedQuantity());
        assertEquals(997, repository.findBySkuId("10001-2").orElseThrow().getAvailableQuantity());
        assertEquals(0, repository.findBySkuId("10001-2").orElseThrow().getReservedQuantity());
        assertEquals(StockReservationStatus.DEDUCTED,
                repository.findReservationByOrderId("order-1").orElseThrow().getStatus());
    }

    @Test
    void deductMissingReservationReturnsFalseWithoutSideEffects() {
        boolean result = repository.deductByOrderId("missing");

        assertFalse(result);
        assertEquals(1000, repository.findBySkuId("10001-1").orElseThrow().getAvailableQuantity());
        assertEquals(0, repository.findBySkuId("10001-1").orElseThrow().getReservedQuantity());
    }

    private static StockReservation reservation(String reservationId, String orderId, String hash,
                                                List<StockReservation.Item> items) {
        return new StockReservation(reservationId, orderId, items, hash, NOW, NOW.plusSeconds(1800));
    }
}
