package com.novashop.order.application.handler;

import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.order.api.dto.PaymentIntentView;
import com.novashop.order.application.command.PayOrderCommand;
import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.port.OrderTransactionPort;
import com.novashop.order.application.port.PaymentCreationPort;
import com.novashop.order.application.port.PaymentCreationPort.CreatedPayment;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.model.OrderStatus;
import com.novashop.order.domain.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 发起支付 Saga：校验归属与状态 → 调 payment 建单 → STOCK_RESERVED → PAYING。 */
@Component
@RequiredArgsConstructor
public class PayOrderHandler {

    private static final String CHANNEL_MOCK = "MOCK";
    private static final String STATUS_PENDING = "PENDING";

    private final OrderRepository orderRepository;
    private final OrderTransactionPort orderTransactions;
    private final PaymentCreationPort paymentCreation;
    private final ClockProvider clock;

    public PaymentIntentView handle(PayOrderCommand cmd) {
        Order order = orderRepository.findById(cmd.getOrderId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
        if (!order.getUserId().equals(cmd.getUserId())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "无权访问该订单");
        }
        if (order.getStatus() != OrderStatus.STOCK_RESERVED) {
            throw new BusinessException(ErrorCode.ORDER_INVALID_STATE, "订单状态不允许支付");
        }

        CreatedPayment payment;
        try {
            payment = paymentCreation.create(new PaymentCreationPort.CreateCommand(
                    order.getOrderId(), order.getUserId(), order.getPayableAmount(),
                    order.getCurrency(), order.getOrderId()));
        } catch (DownstreamUnavailableException e) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "支付服务暂不可用，请稍后重试");
        }

        order.initiatePayment(payment.paymentId(), clock.now());
        Order saved = orderTransactions.markPaying(order);
        return PaymentIntentView.builder()
                .paymentId(saved.getPaymentId())
                .orderId(saved.getOrderId())
                .channel(CHANNEL_MOCK)
                .amount(saved.getPayableAmount())
                .currency(saved.getCurrency())
                .status(STATUS_PENDING)
                .expireAt(payment.expireAt())
                .build();
    }
}
