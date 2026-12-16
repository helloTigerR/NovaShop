package com.novashop.payment.application.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 渠道回调 HMAC-SHA256 验签。
 * expected = lowercase hex HMAC-SHA256(secret, timestamp + "|" + nonce + "|" + rawBody)，常量时间比较。
 */
@Component
public class HmacSignatureVerifier {

    private static final String ALGORITHM = "HmacSHA256";

    private final String secret;

    public HmacSignatureVerifier(@Value("${novashop.payment.hmac-secret:dev-mock-secret}") String secret) {
        this.secret = secret;
    }

    public boolean verify(String timestamp, String nonce, String rawBody, String signature) {
        if (signature == null) {
            return false;
        }
        return constantTimeEquals(sign(timestamp, nonce, rawBody), signature);
    }

    public String sign(String timestamp, String nonce, String rawBody) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            String data = timestamp + "|" + nonce + "|" + (rawBody == null ? "" : rawBody);
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 计算失败", e);
        }
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
