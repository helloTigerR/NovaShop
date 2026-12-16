package com.novashop.order.infrastructure.grpc;

import com.novashop.order.application.exception.DownstreamUnavailableException;
import com.novashop.order.application.port.PaymentCreationPort;
import com.novashop.payment.v1.CreatePaymentRequest;
import com.novashop.payment.v1.CreatePaymentResponse;
import com.novashop.payment.v1.PaymentChannel;
import com.novashop.payment.v1.PaymentServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

/** payment CreatePayment 客户端，1s deadline，不自动重试。 */
@Component
public class GrpcPaymentCreationAdapter implements PaymentCreationPort {

    private final PaymentServiceGrpc.PaymentServiceBlockingStub stub;

    public GrpcPaymentCreationAdapter(@Qualifier("paymentChannel") ManagedChannel channel) {
        this.stub = PaymentServiceGrpc.newBlockingStub(channel);
    }

    @Override
    public CreatedPayment create(CreateCommand command) {
        CreatePaymentRequest request = CreatePaymentRequest.newBuilder()
                .setOrderId(command.orderId())
                .setUserId(command.userId())
                .setAmount(command.amount())
                .setCurrency(command.currency())
                .setChannel(PaymentChannel.PAYMENT_CHANNEL_MOCK)
                .setIdempotencyKey(command.idempotencyKey())
                .build();
        try {
            CreatePaymentResponse response = stub.withDeadlineAfter(1L, TimeUnit.SECONDS)
                    .createPayment(request);
            if (response.getPaymentId().isBlank()) {
                throw new DownstreamUnavailableException("payment", null);
            }
            Instant expireAt = response.hasExpireAt()
                    ? Instant.ofEpochSecond(response.getExpireAt().getSeconds(),
                            response.getExpireAt().getNanos())
                    : null;
            return new CreatedPayment(response.getPaymentId(), expireAt);
        } catch (StatusRuntimeException e) {
            throw new DownstreamUnavailableException("payment", e);
        }
    }
}
