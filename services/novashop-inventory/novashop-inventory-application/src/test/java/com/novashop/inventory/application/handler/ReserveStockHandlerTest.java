package com.novashop.inventory.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.inventory.application.command.ReserveStockCommand;
import com.novashop.inventory.domain.model.StockReservation;
import com.novashop.inventory.domain.model.StockReservationStatus;
import com.novashop.inventory.domain.repository.StockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReserveStockHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

    private StockRepository repository;
    private ReserveStockHandler handler;

    @BeforeEach
    void setUp() {
        repository = mock(StockRepository.class);
        SnowflakeIdGenerator idGenerator = mock(SnowflakeIdGenerator.class);
        when(idGenerator.nextIdString()).thenReturn("reservation-1", "reservation-2");
        when(repository.reserve(any())).thenAnswer(invocation -> invocation.getArgument(0));
        handler = new ReserveStockHandler(repository, idGenerator,
                new ClockProvider(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    void normalizesItemsAndProducesStableRequestHash() {
        ReserveStockCommand first = command("order-1", 0, List.of(
                new ReserveStockCommand.Item("10001-2", 1),
                new ReserveStockCommand.Item("10001-1", 2),
                new ReserveStockCommand.Item("10001-2", 2)));
        ReserveStockCommand reordered = command("order-2", 1800, List.of(
                new ReserveStockCommand.Item("10001-1", 2),
                new ReserveStockCommand.Item("10001-2", 3)));

        StockReservation firstResult = handler.handle(first);
        StockReservation reorderedResult = handler.handle(reordered);

        ArgumentCaptor<StockReservation> captor = ArgumentCaptor.forClass(StockReservation.class);
        verify(repository, org.mockito.Mockito.times(2)).reserve(captor.capture());
        List<StockReservation> saved = captor.getAllValues();
        assertEquals(List.of("10001-1", "10001-2"),
                saved.get(0).getItems().stream().map(StockReservation.Item::getSkuId).toList());
        assertEquals(List.of(2, 3),
                saved.get(0).getItems().stream().map(StockReservation.Item::getQuantity).toList());
        assertEquals(64, saved.get(0).getRequestHash().length());
        assertEquals(saved.get(0).getRequestHash(), saved.get(1).getRequestHash());
        assertEquals(NOW.plusSeconds(1800), firstResult.getExpireAt());
        assertEquals(StockReservationStatus.RESERVED, reorderedResult.getStatus());
    }

    @Test
    void rejectsInvalidQuantityBeforeTouchingRepository() {
        ReserveStockCommand command = command("order-1", 60,
                List.of(new ReserveStockCommand.Item("10001-1", 0)));

        assertThrows(IllegalArgumentException.class, () -> handler.handle(command));
        verify(repository, never()).reserve(any());
    }

    private static ReserveStockCommand command(String orderId, long expireSeconds,
                                                List<ReserveStockCommand.Item> items) {
        return ReserveStockCommand.builder().orderId(orderId).items(items).expireSeconds(expireSeconds).build();
    }
}
