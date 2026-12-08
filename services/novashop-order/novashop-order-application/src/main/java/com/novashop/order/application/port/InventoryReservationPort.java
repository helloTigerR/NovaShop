package com.novashop.order.application.port;

import java.time.Instant;
import java.util.List;

/** inventory 批量预占端口，以 orderId 保证重试幂等。 */
public interface InventoryReservationPort {

    Reservation reserve(ReserveCommand command);

    record ReserveCommand(String orderId, String idempotencyKey, long expireSeconds, List<Item> items) {
        public ReserveCommand {
            items = List.copyOf(items);
        }
    }

    record Item(String skuId, int quantity) {
    }

    record Reservation(String reservationId, Instant expireAt) {
    }
}
