package com.novashop.order.application.port;

/** order 独立校验 identity 访问令牌，只信任 JWT sub。 */
public interface OrderAuthenticator {

    String authenticate(String authorization);
}
