package com.novashop.payment.application.command;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/** 渠道回调命令（来自 REST /payments/callback/{channel}）。 */
@Data
@Builder(toBuilder = true)
public class ChannelCallbackCommand {
    private String channel;
    private String channelTxnId;
    private String paymentId;
    private long amount;
    private String currency;
    private String status; // SUCCESS / FAIL
    private Instant paidAt;
    private String rawBody;
    private String timestamp; // X-Timestamp（秒）
    private String nonce;     // X-Nonce
    private String signature; // X-Signature
}
