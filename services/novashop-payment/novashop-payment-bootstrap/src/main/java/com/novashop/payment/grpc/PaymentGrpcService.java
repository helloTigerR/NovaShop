package com.novashop.payment.grpc;

import com.google.protobuf.Timestamp;
import com.novashop.payment.api.dto.PaymentView;
import com.novashop.payment.application.command.CreatePaymentCommand;
import com.novashop.payment.application.command.CreatePaymentResult;
import com.novashop.payment.application.handler.CreatePaymentHandler;
import com.novashop.payment.application.handler.GetPaymentHandler;
import com.novashop.payment.domain.model.PaymentStatus;
import com.novashop.payment.v1.CreatePaymentRequest;
import com.novashop.payment.v1.CreatePaymentResponse;
import com.novashop.payment.v1.GetPaymentRequest;
import com.novashop.payment.v1.GetPaymentResponse;
import com.novashop.payment.v1.PaymentChannel;
import com.novashop.payment.v1.PaymentServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Payment gRPC 适配器：实现 CreatePayment / GetPayment；
 * ClosePayment 保留生成基类的 UNIMPLEMENTED 行为。
 */
@Component
@RequiredArgsConstructor
public class PaymentGrpcService extends PaymentServiceGrpc.PaymentServiceImplBase {

    private final CreatePaymentHandler createPaymentHandler;
    private final GetPaymentHandler getPaymentHandler;

    @Override
    public void createPayment(CreatePaymentRequest request,
                              StreamObserver<CreatePaymentResponse> responseObserver) {
        try {
            CreatePaymentCommand command = CreatePaymentCommand.builder()
                    .orderId(request.getOrderId())
                    .userId(request.getUserId())
                    .amount(request.getAmount())
                    .currency(request.getCurrency())
                    .channel(channelToString(request.getChannel()))
                    .idempotencyKey(request.getIdempotencyKey())
                    .build();
            CreatePaymentResult result = createPaymentHandler.handle(command);
            CreatePaymentResponse.Builder builder = CreatePaymentResponse.newBuilder()
                    .setPaymentId(result.getPaymentId())
                    .setStatus(statusToProto(result.getStatus()));
            if (result.getExpireAt() != null) {
                builder.setExpireAt(toTimestamp(result.getExpireAt()));
            }
            if (result.getPayParams() != null) {
                builder.putAllPayParams(result.getPayParams());
            }
            responseObserver.onNext(builder.build());
            responseObserver.onCompleted();
        } catch (Exception e) {
            responseObserver.onError(toGrpcException(e));
        }
    }

    @Override
    public void getPayment(GetPaymentRequest request,
                           StreamObserver<GetPaymentResponse> responseObserver) {
        try {
            PaymentView view = getPaymentHandler.handle(request.getPaymentId());
            responseObserver.onNext(GetPaymentResponse.newBuilder()
                    .setPayment(toProto(view))
                    .build());
            responseObserver.onCompleted();
        } catch (Exception e) {
            responseObserver.onError(toGrpcException(e));
        }
    }

    private static com.novashop.payment.v1.PaymentView toProto(PaymentView view) {
        com.novashop.payment.v1.PaymentView.Builder b = com.novashop.payment.v1.PaymentView.newBuilder()
                .setPaymentId(view.getPaymentId())
                .setOrderId(view.getOrderId())
                .setChannel(channelFromString(view.getChannel()))
                .setAmount(view.getAmount())
                .setCurrency(view.getCurrency())
                .setStatus(statusToProto(view.getStatus()));
        if (view.getChannelTxnId() != null) {
            b.setChannelTxnId(view.getChannelTxnId());
        }
        if (view.getCreatedAt() != null) {
            b.setCreatedAt(toTimestamp(view.getCreatedAt()));
        }
        if (view.getSucceededAt() != null) {
            b.setSucceededAt(toTimestamp(view.getSucceededAt()));
        }
        return b.build();
    }

    private static String channelToString(PaymentChannel channel) {
        return switch (channel) {
            case PAYMENT_CHANNEL_MOCK -> "MOCK";
            case PAYMENT_CHANNEL_ALIPAY -> "ALIPAY";
            case PAYMENT_CHANNEL_WECHAT -> "WECHAT";
            default -> "MOCK";
        };
    }

    private static PaymentChannel channelFromString(String channel) {
        if (channel == null) {
            return PaymentChannel.PAYMENT_CHANNEL_UNSPECIFIED;
        }
        return switch (channel) {
            case "MOCK" -> PaymentChannel.PAYMENT_CHANNEL_MOCK;
            case "ALIPAY" -> PaymentChannel.PAYMENT_CHANNEL_ALIPAY;
            case "WECHAT" -> PaymentChannel.PAYMENT_CHANNEL_WECHAT;
            default -> PaymentChannel.PAYMENT_CHANNEL_UNSPECIFIED;
        };
    }

    private static com.novashop.payment.v1.PaymentStatus statusToProto(PaymentStatus status) {
        return switch (status) {
            case PENDING -> com.novashop.payment.v1.PaymentStatus.PAYMENT_STATUS_PENDING;
            case SUCCEEDED -> com.novashop.payment.v1.PaymentStatus.PAYMENT_STATUS_SUCCEEDED;
            case FAILED -> com.novashop.payment.v1.PaymentStatus.PAYMENT_STATUS_FAILED;
            case CLOSED -> com.novashop.payment.v1.PaymentStatus.PAYMENT_STATUS_CLOSED;
            case REFUNDED -> com.novashop.payment.v1.PaymentStatus.PAYMENT_STATUS_REFUNDED;
        };
    }

    private static Timestamp toTimestamp(Instant instant) {
        return Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }

    private static StatusRuntimeException toGrpcException(Exception e) {
        String name = e.getClass().getSimpleName();
        Status status = switch (name) {
            case "PaymentNotFoundException" -> Status.NOT_FOUND;
            case "PaymentInvalidStateException",
                 "PaymentAlreadyExistsException",
                 "PaymentChannelTxnConflictException" -> Status.FAILED_PRECONDITION;
            case "IllegalArgumentException" -> Status.INVALID_ARGUMENT;
            default -> Status.INTERNAL;
        };
        return status.withDescription(name + ": " + e.getMessage()).asRuntimeException();
    }
}
