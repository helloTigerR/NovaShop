package com.novashop.payment.infrastructure.persistence;

import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.domain.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** docker 环境的支付单聚合 JPA 仓储。唯一键冲突由事务端口在事务外转换。 */
@Repository
@Profile("docker")
@RequiredArgsConstructor
public class JpaPaymentRepository implements PaymentRepository {

    private final PaymentJpaRepository paymentJpa;

    @Override
    public Payment save(Payment payment) {
        return toDomain(paymentJpa.saveAndFlush(toEntity(payment)));
    }

    @Override
    public Optional<Payment> findById(String paymentId) {
        return paymentJpa.findById(paymentId).map(JpaPaymentRepository::toDomain);
    }

    @Override
    public Optional<Payment> findByOrderId(String orderId) {
        return paymentJpa.findByOrderId(orderId).map(JpaPaymentRepository::toDomain);
    }

    @Override
    public Optional<Payment> findByChannelTxnId(String channelTxnId) {
        return paymentJpa.findByChannelTxnId(channelTxnId).map(JpaPaymentRepository::toDomain);
    }

    private static PaymentJpaEntity toEntity(Payment payment) {
        PaymentJpaEntity entity = new PaymentJpaEntity();
        entity.setPaymentId(payment.getPaymentId());
        entity.setOrderId(payment.getOrderId());
        entity.setUserId(payment.getUserId());
        entity.setIdempotencyKey(payment.getIdempotencyKey());
        entity.setAmount(payment.getAmount());
        entity.setCurrency(payment.getCurrency());
        entity.setChannel(payment.getChannel());
        entity.setChannelTxnId(payment.getChannelTxnId());
        entity.setStatus(payment.getStatus().name());
        entity.setExpireAt(payment.getExpireAt());
        entity.setSucceededAt(payment.getSucceededAt());
        entity.setCreatedAt(payment.getCreatedAt());
        entity.setVersion(payment.getVersion());
        return entity;
    }

    private static Payment toDomain(PaymentJpaEntity entity) {
        return Payment.reconstitute(entity.getPaymentId(), entity.getOrderId(), entity.getUserId(),
                entity.getIdempotencyKey(), entity.getAmount(), entity.getCurrency(),
                entity.getChannel(), entity.getChannelTxnId(), PaymentStatus.valueOf(entity.getStatus()),
                entity.getCreatedAt(), entity.getExpireAt(), entity.getSucceededAt(), entity.getVersion());
    }
}
