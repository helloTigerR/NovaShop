package com.novashop.payment.application.handler;

import com.novashop.payment.api.dto.PaymentView;
import com.novashop.payment.application.service.PaymentViewMapper;
import com.novashop.payment.domain.model.Payment;
import com.novashop.payment.domain.repository.PaymentNotFoundException;
import com.novashop.payment.domain.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 查询支付单，不存在抛 PAY-6002。 */
@Component
@RequiredArgsConstructor
public class GetPaymentHandler {

    private final PaymentRepository paymentRepository;

    public PaymentView handle(String paymentId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(PaymentNotFoundException::new);
        return PaymentViewMapper.toView(payment);
    }
}
