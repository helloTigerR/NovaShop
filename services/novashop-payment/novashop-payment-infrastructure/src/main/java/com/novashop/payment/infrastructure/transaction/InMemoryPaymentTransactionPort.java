package com.novashop.payment.infrastructure.transaction;

import com.novashop.payment.application.port.PaymentTransactionPort;
import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.repository.OutboxRepository;
import com.novashop.payment.domain.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** local 短临界区写入，不装配数据库事务管理器。 */
@Component
@Profile("local")
@RequiredArgsConstructor
public class InMemoryPaymentTransactionPort implements PaymentTransactionPort {

    private final PaymentRepository paymentRepository;
    private final OutboxRepository outboxRepository;

    @Override
    public synchronized Payment create(Payment payment) {
        return paymentRepository.save(payment);
    }

    @Override
    public synchronized Payment markSucceeded(Payment payment, OutboxItem succeededEvent) {
        Payment saved = paymentRepository.save(payment);
        outboxRepository.save(succeededEvent);
        return saved;
    }
}
