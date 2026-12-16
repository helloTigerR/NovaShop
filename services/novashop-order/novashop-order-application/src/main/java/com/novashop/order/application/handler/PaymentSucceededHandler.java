package com.novashop.order.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.application.port.StockDeductionPort;
import com.novashop.order.application.service.OrderEventFactory;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * 消费支付成功：幂等守卫（已 PAID 直接返回）→ 扣减库存 → PAYING→PAID → 写 order.paid Outbox。
 * 库存扣减必须位于本地 PAID 事务之前：扣减按 orderId 幂等，本地事务失败时 Kafka 重投可安全重试；
 * 若先落 PAID，扣减失败后的重投会被幂等守卫跳过，导致库存永远未扣减。
 */
@Component
@RequiredArgsConstructor
public class PaymentSucceededHandler {

    private final OrderRepository orderRepository;
    private final OrderTransactionPort orderTransactions;
    private final StockDeductionPort stockDeduction;
    private final OrderEventFactory eventFactory;

    public void handle(String orderId, String paymentId, Instant paidAt) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
        if (order.getStatus() == OrderStatus.PAID) {
            return;
        }
        stockDeduction.deduct(orderId);
        order.markPaid(paidAt);
        OutboxItem paidEvent = eventFactory.orderPaid(order, paidAt);
        orderTransactions.markPaid(order, paidEvent);
    }
}
