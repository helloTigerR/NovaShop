package com.novashop.order.infrastructure.transaction;

import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderRepository;
import com.novashop.order.domain.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** local 短临界区写入，不装配数据库事务管理器。 */
@Component
@Profile("local")
@RequiredArgsConstructor
public class InMemoryOrderTransactionPort implements OrderTransactionPort {

    private final OrderRepository orderRepository;
    private final OutboxRepository outboxRepository;

    @Override
    public synchronized Order create(Order order, OutboxItem createdEvent) {
        Order saved = orderRepository.save(order);
        outboxRepository.save(createdEvent);
        return saved;
    }

    @Override
    public synchronized Order markStockReserved(Order order) {
        return orderRepository.save(order);
    }

    @Override
    public synchronized Order markPaying(Order order) {
        return orderRepository.save(order);
    }

    @Override
    public synchronized Order markPaid(Order order, OutboxItem outboxEvent) {
        Order saved = orderRepository.save(order);
        outboxRepository.save(outboxEvent);
        return saved;
    }

    @Override
    public synchronized Order closeForInsufficientStock(Order order, OutboxItem closedEvent) {
        Order saved = orderRepository.save(order);
        outboxRepository.save(closedEvent);
        return saved;
    }
}
