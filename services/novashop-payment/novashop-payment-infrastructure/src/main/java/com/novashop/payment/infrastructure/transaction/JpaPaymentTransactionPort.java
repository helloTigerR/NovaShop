package com.novashop.payment.infrastructure.transaction;

import com.novashop.payment.application.port.PaymentTransactionPort;
import com.novashop.payment.domain.model.OutboxItem;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.repository.PaymentAlreadyExistsException;
import com.novashop.payment.domain.repository.PaymentChannelTxnConflictException;
import com.novashop.payment.domain.repository.PaymentRepository;
import com.novashop.payment.domain.repository.OutboxRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** docker 独立显式事务，确保支付单与 Outbox 同提交/同回滚；唯一键冲突在事务外转换。 */
@Component
@Profile("docker")
public class JpaPaymentTransactionPort implements PaymentTransactionPort {

    private final PaymentRepository paymentRepository;
    private final OutboxRepository outboxRepository;
    private final TransactionTemplate transactionTemplate;

    public JpaPaymentTransactionPort(PaymentRepository paymentRepository, OutboxRepository outboxRepository,
                                     PlatformTransactionManager transactionManager) {
        this.paymentRepository = paymentRepository;
        this.outboxRepository = outboxRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public Payment create(Payment payment) {
        try {
            return transactionTemplate.execute(status -> paymentRepository.save(payment));
        } catch (DataIntegrityViolationException e) {
            throw translateConflict(payment);
        }
    }

    @Override
    public Payment markSucceeded(Payment payment, OutboxItem succeededEvent) {
        try {
            return transactionTemplate.execute(status -> {
                Payment saved = paymentRepository.save(payment);
                outboxRepository.save(succeededEvent);
                return saved;
            });
        } catch (DataIntegrityViolationException e) {
            throw translateConflict(payment);
        }
    }

    private RuntimeException translateConflict(Payment payment) {
        if (paymentRepository.findByOrderId(payment.getOrderId())
                .filter(existing -> !existing.getPaymentId().equals(payment.getPaymentId()))
                .isPresent()) {
            return new PaymentAlreadyExistsException();
        }
        if (payment.getChannelTxnId() != null
                && paymentRepository.findByChannelTxnId(payment.getChannelTxnId())
                .filter(existing -> !existing.getPaymentId().equals(payment.getPaymentId()))
                .isPresent()) {
            return new PaymentChannelTxnConflictException();
        }
        return new IllegalStateException("支付单写入冲突", new DataIntegrityViolationException("unknown"));
    }
}
