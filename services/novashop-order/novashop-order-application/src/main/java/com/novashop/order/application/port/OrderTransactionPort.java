package com.novashop.order.application.port;

import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OutboxItem;

/** 短事务写入端口，gRPC 调用必须在该端口边界之外执行。 */
public interface OrderTransactionPort {

    Order create(Order order, OutboxItem createdEvent);

    Order markStockReserved(Order order);

    Order markPaying(Order order);

    Order markPaid(Order order, OutboxItem outboxEvent);

    Order closeForInsufficientStock(Order order, OutboxItem closedEvent);
}
