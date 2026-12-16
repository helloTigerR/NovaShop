package com.novashop.inventory.infrastructure.persistence;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.model.StockReservationConflictException;
import com.novashop.inventory.domain.model.StockReservationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JpaStockRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

    private StockJpaRepository stockJpa;
    private StockReservationJpaRepository reservationJpa;
    private StockReservationItemJpaRepository itemJpa;
    private JpaStockRepository repository;

    @BeforeEach
    void setUp() {
        stockJpa = mock(StockJpaRepository.class);
        reservationJpa = mock(StockReservationJpaRepository.class);
        itemJpa = mock(StockReservationItemJpaRepository.class);
        PlatformTransactionManager transactionManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };
        repository = new JpaStockRepository(stockJpa, reservationJpa, itemJpa,
                new TransactionTemplate(transactionManager));
        when(reservationJpa.findByOrderId(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void updatesEverySkuInSortedOrderBeforeSavingReservation() {
        when(stockJpa.reserve(anyString(), anyInt())).thenReturn(1);
        StockReservation reservation = reservation("reservation-1", "order-1", "hash-1", List.of(
                new StockReservation.Item("10002-1", 1),
                new StockReservation.Item("10001-1", 2)));

        repository.reserve(reservation);

        InOrder updates = inOrder(stockJpa);
        updates.verify(stockJpa).reserve("10001-1", 2);
        updates.verify(stockJpa).reserve("10002-1", 1);
        verify(reservationJpa).saveAndFlush(any());
        verify(itemJpa).saveAll(any());
        verify(itemJpa).flush();
    }

    @Test
    void failedConditionalUpdateRejectsWholeReservation() {
        when(stockJpa.reserve("10001-1", 2)).thenReturn(1);
        when(stockJpa.reserve("10002-1", 1)).thenReturn(0);
        StockReservation reservation = reservation("reservation-1", "order-1", "hash-1", List.of(
                new StockReservation.Item("10002-1", 1),
                new StockReservation.Item("10001-1", 2)));

        BusinessException exception = assertThrows(BusinessException.class, () -> repository.reserve(reservation));

        assertEquals(ErrorCode.STOCK_INSUFFICIENT, exception.getErrorCode());
        verify(reservationJpa, never()).saveAndFlush(any());
        verify(itemJpa, never()).saveAll(any());
    }

    @Test
    void uniqueOrderRaceRereadsCommittedReservation() {
        StockReservation requested = reservation("reservation-new", "order-1", "hash-1",
                List.of(new StockReservation.Item("10001-1", 2)));
        StockReservationJpaEntity committed = entity("reservation-committed", "order-1", "hash-1");
        when(stockJpa.reserve(anyString(), anyInt())).thenReturn(1);
        when(reservationJpa.findByOrderId("order-1"))
                .thenReturn(Optional.empty(), Optional.of(committed));
        when(reservationJpa.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate order_id"));
        StockReservationItemJpaEntity committedItem = new StockReservationItemJpaEntity();
        committedItem.setReservationId("reservation-committed");
        committedItem.setSkuId("10001-1");
        committedItem.setQuantity(2);
        when(itemJpa.findByReservationIdOrderBySkuId("reservation-committed")).thenReturn(List.of(committedItem));

        StockReservation result = repository.reserve(requested);

        assertEquals("reservation-committed", result.getReservationId());
        assertEquals(2, result.getItems().get(0).getQuantity());
        verify(reservationJpa, org.mockito.Mockito.times(2)).findByOrderId("order-1");
    }

    @Test
    void uniqueOrderRaceWithDifferentHashReportsConflict() {
        StockReservation requested = reservation("reservation-new", "order-1", "hash-new",
                List.of(new StockReservation.Item("10001-1", 2)));
        StockReservationJpaEntity committed = entity("reservation-committed", "order-1", "hash-original");
        when(stockJpa.reserve(anyString(), anyInt())).thenReturn(1);
        when(reservationJpa.findByOrderId("order-1"))
                .thenReturn(Optional.empty(), Optional.of(committed));
        when(reservationJpa.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate order_id"));
        when(itemJpa.findByReservationIdOrderBySkuId("reservation-committed")).thenReturn(List.of());

        assertThrows(StockReservationConflictException.class, () -> repository.reserve(requested));
    }

    @Test
    void deductByOrderIdUpdatesReservedInSortedOrderAndMarksDeducted() {
        StockReservationJpaEntity reserved = entity("reservation-1", "order-1", "hash-1");
        when(reservationJpa.findByOrderId("order-1")).thenReturn(Optional.of(reserved));
        when(itemJpa.findByReservationIdOrderBySkuId("reservation-1")).thenReturn(List.of(
                itemEntity("reservation-1", "10002-1", 1),
                itemEntity("reservation-1", "10001-1", 2)));
        when(stockJpa.deduct(anyString(), anyInt())).thenReturn(1);

        boolean result = repository.deductByOrderId("order-1");

        assertTrue(result);
        InOrder updates = inOrder(stockJpa);
        updates.verify(stockJpa).deduct("10001-1", 2);
        updates.verify(stockJpa).deduct("10002-1", 1);
        verify(reservationJpa).markDeducted("reservation-1");
    }

    @Test
    void deductByOrderIdIsIdempotentWhenAlreadyDeducted() {
        StockReservationJpaEntity deducted = entity("reservation-1", "order-1", "hash-1");
        deducted.setStatus(StockReservationStatus.DEDUCTED.name());
        when(reservationJpa.findByOrderId("order-1")).thenReturn(Optional.of(deducted));

        boolean result = repository.deductByOrderId("order-1");

        assertTrue(result);
        verify(stockJpa, never()).deduct(anyString(), anyInt());
        verify(reservationJpa, never()).markDeducted(anyString());
    }

    @Test
    void deductByOrderIdMissingReturnsFalse() {
        boolean result = repository.deductByOrderId("order-1");

        assertFalse(result);
        verify(stockJpa, never()).deduct(anyString(), anyInt());
        verify(reservationJpa, never()).markDeducted(anyString());
    }

    @Test
    void deductByOrderIdRollsBackWhenConditionalUpdateFails() {
        StockReservationJpaEntity reserved = entity("reservation-1", "order-1", "hash-1");
        when(reservationJpa.findByOrderId("order-1")).thenReturn(Optional.of(reserved));
        when(itemJpa.findByReservationIdOrderBySkuId("reservation-1")).thenReturn(List.of(
                itemEntity("reservation-1", "10001-1", 2),
                itemEntity("reservation-1", "10002-1", 1)));
        when(stockJpa.deduct("10001-1", 2)).thenReturn(1);
        when(stockJpa.deduct("10002-1", 1)).thenReturn(0);

        assertThrows(IllegalStateException.class, () -> repository.deductByOrderId("order-1"));

        verify(reservationJpa, never()).markDeducted(anyString());
    }

    private static StockReservationItemJpaEntity itemEntity(String reservationId, String skuId, int quantity) {
        StockReservationItemJpaEntity entity = new StockReservationItemJpaEntity();
        entity.setReservationId(reservationId);
        entity.setSkuId(skuId);
        entity.setQuantity(quantity);
        return entity;
    }

    private static StockReservation reservation(String reservationId, String orderId, String hash,
                                                List<StockReservation.Item> items) {
        return new StockReservation(reservationId, orderId, items, hash, NOW, NOW.plusSeconds(1800));
    }

    private static StockReservationJpaEntity entity(String reservationId, String orderId, String hash) {
        StockReservationJpaEntity entity = new StockReservationJpaEntity();
        entity.setReservationId(reservationId);
        entity.setOrderId(orderId);
        entity.setRequestHash(hash);
        entity.setStatus(StockReservationStatus.RESERVED.name());
        entity.setCreatedAt(NOW);
        entity.setExpireAt(NOW.plusSeconds(1800));
        return entity;
    }
}
