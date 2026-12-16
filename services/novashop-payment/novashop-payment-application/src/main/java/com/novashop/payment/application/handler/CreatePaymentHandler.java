package com.novashop.payment.application.handler;

import com.novashop.common.id.SnowflakeIdGenerator;
import com.novashop.common.time.ClockProvider;
import com.novashop.payment.application.command.CreatePaymentCommand;
import com.novashop.payment.application.command.CreatePaymentResult;
import com.novashop.payment.application.port.PaymentTransactionPort;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.domain.repository.PaymentAlreadyExistsException;
import com.novashop.payment.domain.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 创建支付单。按 orderId 幂等：已存在则返回同一 paymentId（AC-2）；
 * 并发唯一键冲突时回读胜者，保证不重复落单。
 */
@Component
@RequiredArgsConstructor
public class CreatePaymentHandler {

    private static final long EXPIRE_SECONDS = 1800L;

    private final PaymentRepository paymentRepository;
    private final PaymentTransactionPort transactionPort;
    private final SnowflakeIdGenerator idGenerator;
    private final ClockProvider clock;

    public CreatePaymentResult handle(CreatePaymentCommand cmd) {
        Optional<Payment> existing = paymentRepository.findByOrderId(cmd.getOrderId());
        if (existing.isPresent()) {
            return toResult(existing.get());
        }
        String paymentId = idGenerator.nextIdString();
        Instant now = clock.now();
        Payment payment = Payment.create(paymentId, cmd.getOrderId(), cmd.getUserId(),
                cmd.getAmount(), normalizeCurrency(cmd.getCurrency()), normalizeChannel(cmd.getChannel()),
                now, now.plusSeconds(EXPIRE_SECONDS));
        try {
            payment = transactionPort.create(payment);
        } catch (PaymentAlreadyExistsException race) {
            payment = paymentRepository.findByOrderId(cmd.getOrderId()).orElseThrow();
        }
        return toResult(payment);
    }

    private static CreatePaymentResult toResult(Payment payment) {
        Map<String, String> payParams = new HashMap<>();
        payParams.put("channel", payment.getChannel());
        if (PaymentStatus.PENDING == payment.getStatus()) {
            payParams.put("payUrl", "mock://pay/" + payment.getPaymentId());
        }
        return CreatePaymentResult.builder()
                .paymentId(payment.getPaymentId())
                .status(payment.getStatus())
                .expireAt(payment.getExpireAt())
                .payParams(payParams)
                .build();
    }

    private static String normalizeCurrency(String currency) {
        return currency == null || currency.isBlank() ? "CNY" : currency;
    }

    private static String normalizeChannel(String channel) {
        return channel == null || channel.isBlank() ? "MOCK" : channel;
    }
}
