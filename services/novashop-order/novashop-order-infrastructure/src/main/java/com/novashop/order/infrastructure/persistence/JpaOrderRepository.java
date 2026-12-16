package com.novashop.order.infrastructure.persistence;

import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderItem;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.repository.OrderRepository;
import com.novashop.order.domain.repository.OrderVersionConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/** docker 环境的订单聚合 JPA 仓储。 */
@Repository
@Profile("docker")
@RequiredArgsConstructor
public class JpaOrderRepository implements OrderRepository {

    private final OrderJpaRepository orderJpa;
    private final OrderItemJpaRepository itemJpa;

    @Override
    public Order save(Order order) {
        boolean creating = !orderJpa.existsById(order.getOrderId());
        try {
            OrderJpaEntity saved = orderJpa.saveAndFlush(toEntity(order));
            if (creating) {
                itemJpa.saveAll(order.getItems().stream()
                        .map(item -> toEntity(order.getOrderId(), item)).collect(Collectors.toList()));
            }
            return toDomain(saved, itemJpa.findByOrderIdOrderBySkuIdAsc(order.getOrderId()));
        } catch (OptimisticLockingFailureException e) {
            throw new OrderVersionConflictException();
        }
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return orderJpa.findById(orderId).map(entity ->
                toDomain(entity, itemJpa.findByOrderIdOrderBySkuIdAsc(orderId)));
    }

    @Override
    public Optional<Order> findByIdempotencyKey(String userId, String idempotencyKey) {
        return orderJpa.findByUserIdAndIdempotencyKey(userId, idempotencyKey)
                .map(entity -> toDomain(entity,
                        itemJpa.findByOrderIdOrderBySkuIdAsc(entity.getOrderId())));
    }

    private static OrderJpaEntity toEntity(Order order) {
        OrderJpaEntity entity = new OrderJpaEntity();
        entity.setOrderId(order.getOrderId());
        entity.setUserId(order.getUserId());
        entity.setIdempotencyKey(order.getIdempotencyKey());
        entity.setRequestHash(order.getRequestHash());
        entity.setStatus(order.getStatus().name());
        entity.setTotalAmount(order.getTotalAmount());
        entity.setPayableAmount(order.getPayableAmount());
        entity.setCurrency(order.getCurrency());
        entity.setAddressId(order.getAddressId());
        entity.setRemark(order.getRemark());
        entity.setReservationId(order.getReservationId());
        entity.setCloseReason(order.getCloseReason());
        entity.setPaymentId(order.getPaymentId());
        entity.setPaidAt(order.getPaidAt());
        entity.setCreatedAt(order.getCreatedAt());
        entity.setExpireAt(order.getExpireAt());
        entity.setVersion(order.getVersion());
        return entity;
    }

    private static OrderItemJpaEntity toEntity(String orderId, OrderItem item) {
        OrderItemJpaEntity entity = new OrderItemJpaEntity();
        entity.setOrderId(orderId);
        entity.setSkuId(item.getSkuId());
        entity.setSkuName(item.getSkuName());
        entity.setQuantity(item.getQuantity());
        entity.setUnitPriceAmount(item.getUnitPriceAmount());
        return entity;
    }

    private static Order toDomain(OrderJpaEntity entity, List<OrderItemJpaEntity> items) {
        return Order.reconstitute(entity.getOrderId(), entity.getUserId(),
                items.stream().map(item -> OrderItem.reconstitute(item.getSkuId(), item.getSkuName(),
                        item.getQuantity(), item.getUnitPriceAmount())).collect(Collectors.toList()),
                entity.getIdempotencyKey(), entity.getRequestHash(), entity.getAddressId(),
                entity.getRemark(), entity.getTotalAmount(), entity.getPayableAmount(),
                entity.getCurrency(), entity.getCreatedAt(), entity.getExpireAt(),
                OrderStatus.valueOf(entity.getStatus()), entity.getReservationId(),
                entity.getCloseReason(), entity.getPaymentId(), entity.getPaidAt(),
                entity.getVersion());
    }
}
