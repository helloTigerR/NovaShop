package com.novashop.inventory.application.handler;

import com.novashop.inventory.application.DeductStockResult;
import com.novashop.inventory.application.command.DeductStockCommand;
import com.novashop.inventory.domain.repository.StockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeductStockHandlerTest {

    private StockRepository repository;
    private DeductStockHandler handler;

    @BeforeEach
    void setUp() {
        repository = mock(StockRepository.class);
        handler = new DeductStockHandler(repository);
    }

    @Test
    void delegatesToRepositoryAndReturnsDeductedTrue() {
        when(repository.deductByOrderId("order-1")).thenReturn(true);

        DeductStockResult result = handler.handle(DeductStockCommand.builder().orderId("order-1").build());

        assertTrue(result.deducted());
        verify(repository).deductByOrderId("order-1");
    }

    @Test
    void returnsDeductedFalseWhenRepositoryReportsNoReservation() {
        when(repository.deductByOrderId("order-1")).thenReturn(false);

        DeductStockResult result = handler.handle(DeductStockCommand.builder().orderId("order-1").build());

        assertFalse(result.deducted());
        verify(repository).deductByOrderId("order-1");
    }

    @Test
    void rejectsBlankOrderIdBeforeTouchingRepository() {
        assertThrows(IllegalArgumentException.class,
                () -> handler.handle(DeductStockCommand.builder().orderId("  ").build()));
        verify(repository, never()).deductByOrderId(org.mockito.ArgumentMatchers.anyString());
    }
}
