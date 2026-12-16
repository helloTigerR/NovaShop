package com.novashop.order.infrastructure.transaction;

import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OutboxItem;
import com.novashop.order.domain.repository.OrderAlreadyExistsException;
import com.novashop.order.domain.repository.OrderRepository;
import com.novashop.order.domain.repository.OutboxRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** docker 独立显式事务，确保订单、明细和 Outbox 同提交/同回滚。 */
@Component
@Profile("docker")
public class JpaOrderTransactionPort implements OrderTransactionPort {

    private final OrderRepository orderRepository;
    private final OutboxRepository outboxRepository;
    private final TransactionTemplate transactionTemplate;

    public JpaOrderTransactionPort(OrderRepository orderRepository, OutboxRepository outboxRepository,
                                   PlatformTransactionManager transactionManager) {
        this.orderRepository = orderRepository;
        this.outboxRepository = outboxRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public Order create(Order order, OutboxItem createdEvent) {
        try {
            return transactionTemplate.execute(status -> {
                Order saved = orderRepository.save(order);
                outboxRepository.save(createdEvent);
                return saved;
            });
        } catch (DataIntegrityViolationException e) {
            if (orderRepository.findByIdempotencyKey(order.getUserId(), order.getIdempotencyKey()).isPresent()) {
                throw new OrderAlreadyExistsException();
            }
            throw e;
        }
    }

    @Override
    public Order markStockReserved(Order order) {
        return transactionTemplate.execute(status -> orderRepository.save(order));
    }

    @Override
    public Order markPaying(Order order) {
        return transactionTemplate.execute(status -> orderRepository.save(order));
    }

    @Override
    public Order markPaid(Order order, OutboxItem outboxEvent) {
        return transactionTemplate.execute(status -> {
            Order saved = orderRepository.save(order);
            outboxRepository.save(outboxEvent);
            return saved;
        });
    }

    @Override
    public Order closeForInsufficientStock(Order order, OutboxItem closedEvent) {
        return transactionTemplate.execute(status -> {
            Order saved = orderRepository.save(order);
            outboxRepository.save(closedEvent);
            return saved;
        });
    }
}
