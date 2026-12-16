package com.novashop.payment.application.port;

/** payment 独立校验 identity 访问令牌，只信任 JWT sub。 */
public interface PaymentAuthenticator {

    String authenticate(String authorization);
}
