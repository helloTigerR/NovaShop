package com.novashop.payment.application.port;

/** 渠道回调 nonce 去重存储。true=首次登记成功，false=重复 nonce。 */
public interface PaymentCallbackNonceStore {

    boolean tryRegister(String channel, String nonce);
}
