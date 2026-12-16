package com.novashop.payment.infrastructure.repository;

import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.domain.repository.PaymentAlreadyExistsException;
import com.novashop.payment.domain.repository.PaymentChannelTxnConflictException;
import com.novashop.payment.domain.repository.PaymentRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** local 内存仓储：order_id / channel_txn_id 唯一键与乐观锁语义和 JPA 对齐。 */
@Repository
@Profile("local")
public class InMemoryPaymentRepository implements PaymentRepository {

    private final Map<String, Payment> store = new HashMap<>();
    private final Map<String, String> orderIdIndex = new HashMap<>();
    private final Map<String, String> channelTxnIndex = new HashMap<>();

    @Override
    public synchronized Payment save(Payment payment) {
        Payment persisted = store.get(payment.getPaymentId());
        if (persisted == null) {
            if (orderIdIndex.containsKey(payment.getOrderId())) {
                throw new PaymentAlreadyExistsException();
            }
            if (payment.getChannelTxnId() != null
                    && channelTxnIndex.containsKey(payment.getChannelTxnId())) {
                throw new PaymentChannelTxnConflictException();
            }
            persisted = copy(payment, 0L);
            store.put(payment.getPaymentId(), persisted);
            orderIdIndex.put(payment.getOrderId(), payment.getPaymentId());
            if (payment.getChannelTxnId() != null) {
                channelTxnIndex.put(payment.getChannelTxnId(), payment.getPaymentId());
            }
            return copy(persisted);
        }
        if (persisted.getVersion() != payment.getVersion()) {
            throw new IllegalStateException("支付单版本已变化");
        }
        String oldTxn = persisted.getChannelTxnId();
        String newTxn = payment.getChannelTxnId();
        if (newTxn != null && !newTxn.equals(oldTxn)
                && channelTxnIndex.containsKey(newTxn)
                && !channelTxnIndex.get(newTxn).equals(payment.getPaymentId())) {
            throw new PaymentChannelTxnConflictException();
        }
        if (oldTxn != null && !oldTxn.equals(newTxn)) {
            channelTxnIndex.remove(oldTxn);
        }
        persisted = copy(payment, persisted.getVersion() + 1);
        store.put(payment.getPaymentId(), persisted);
        if (newTxn != null) {
            channelTxnIndex.put(newTxn, payment.getPaymentId());
        }
        return copy(persisted);
    }

    @Override
    public synchronized Optional<Payment> findById(String paymentId) {
        return Optional.ofNullable(store.get(paymentId)).map(InMemoryPaymentRepository::copy);
    }

    @Override
    public synchronized Optional<Payment> findByOrderId(String orderId) {
        String paymentId = orderIdIndex.get(orderId);
        return paymentId == null ? Optional.empty() : findById(paymentId);
    }

    @Override
    public synchronized Optional<Payment> findByChannelTxnId(String channelTxnId) {
        if (channelTxnId == null) {
            return Optional.empty();
        }
        String paymentId = channelTxnIndex.get(channelTxnId);
        return paymentId == null ? Optional.empty() : findById(paymentId);
    }

    private static Payment copy(Payment payment) {
        return copy(payment, payment.getVersion());
    }

    private static Payment copy(Payment payment, long version) {
        return Payment.reconstitute(payment.getPaymentId(), payment.getOrderId(), payment.getUserId(),
                payment.getIdempotencyKey(), payment.getAmount(), payment.getCurrency(),
                payment.getChannel(), payment.getChannelTxnId(), payment.getStatus(),
                payment.getCreatedAt(), payment.getExpireAt(), payment.getSucceededAt(), version);
    }
}
