package com.novashop.order.application.port;

import java.time.Instant;

/** payment 建单端口，以 orderId 作为幂等键（payment 侧同单只一笔支付）。 */
public interface PaymentCreationPort {

    CreatedPayment create(CreateCommand command);

    record CreateCommand(String orderId, String userId, long amount, String currency,
                         String idempotencyKey) {
    }

    record CreatedPayment(String paymentId, Instant expireAt) {
    }
}
