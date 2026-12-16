package com.novashop.order.domain.model;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrderTest {

    private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

    @Test
    void reconstitutesSnapshotsAndUsesStateMachineForReservation() {
        Order order = newOrder();
        order.markStockReserved("reservation-1");

        Order restored = Order.reconstitute(order.getOrderId(), order.getUserId(), order.getItems(),
                order.getIdempotencyKey(), order.getRequestHash(), order.getAddressId(), order.getRemark(),
                order.getTotalAmount(), order.getPayableAmount(), order.getCurrency(), order.getCreatedAt(),
                order.getExpireAt(), order.getStatus(), order.getReservationId(), order.getCloseReason(),
                order.getPaymentId(), order.getPaidAt(), 7L);

        assertEquals(OrderStatus.STOCK_RESERVED, restored.getStatus());
        assertEquals("reservation-1", restored.getReservationId());
        assertEquals("真实 SKU", restored.getItems().getFirst().getSkuName());
        assertEquals(200L, restored.getTotalAmount());
        assertEquals(7L, restored.getVersion());

        BusinessException invalid = assertThrows(BusinessException.class,
                () -> restored.transition(OrderStatus.CREATED));
        assertEquals(ErrorCode.ORDER_INVALID_STATE, invalid.getErrorCode());
    }

    @Test
    void itemSubtotalAndOrderTotalRejectOverflow() {
        OrderItem item = new OrderItem("sku", "名称", 2, Long.MAX_VALUE);
        assertThrows(ArithmeticException.class, item::subtotalAmount);
        assertThrows(ArithmeticException.class, () -> new Order("order", "user",
                List.of(new OrderItem("a", "A", 1, Long.MAX_VALUE),
                        new OrderItem("b", "B", 1, 1L)),
                "key", "hash", "address", null, "CNY", NOW, NOW.plusSeconds(1800)));
    }

    @Test
    void initiatePaymentMovesStockReservedToPayingAndStoresPaymentId() {
        Order order = newOrder();
        order.markStockReserved("reservation-1");

        order.initiatePayment("payment-1", NOW);

        assertEquals(OrderStatus.PAYING, order.getStatus());
        assertEquals("payment-1", order.getPaymentId());
    }

    @Test
    void initiatePaymentFromNonStockReservedThrowsOrd5001() {
        Order created = newOrder();
        BusinessException invalid = assertThrows(BusinessException.class,
                () -> created.initiatePayment("payment-1", NOW));
        assertEquals(ErrorCode.ORDER_INVALID_STATE, invalid.getErrorCode());
    }

    @Test
    void markPaidMovesPayingToPaidAndStoresPaidAt() {
        Order order = newOrder();
        order.markStockReserved("reservation-1");
        order.initiatePayment("payment-1", NOW);

        Instant paidAt = NOW.plusSeconds(60);
        order.markPaid(paidAt);

        assertEquals(OrderStatus.PAID, order.getStatus());
        assertEquals(paidAt, order.getPaidAt());
    }

    @Test
    void markPaidIsIdempotentWhenAlreadyPaid() {
        Order order = newOrder();
        order.markStockReserved("reservation-1");
        order.initiatePayment("payment-1", NOW);
        Instant first = NOW.plusSeconds(60);
        order.markPaid(first);

        order.markPaid(first.plusSeconds(30));

        assertEquals(OrderStatus.PAID, order.getStatus());
        assertEquals(first, order.getPaidAt());
    }

    @Test
    void markPaidFromNonPayingThrowsOrd5001() {
        Order created = newOrder();
        BusinessException invalid = assertThrows(BusinessException.class, () -> created.markPaid(NOW));
        assertEquals(ErrorCode.ORDER_INVALID_STATE, invalid.getErrorCode());
    }

    private static Order newOrder() {
        return new Order("order-1", "user-1",
                List.of(new OrderItem("sku-1", "真实 SKU", 2, 100L)),
                "key-1", "hash-1", "address-1", "remark", "CNY", NOW, NOW.plusSeconds(1800));
    }
}
