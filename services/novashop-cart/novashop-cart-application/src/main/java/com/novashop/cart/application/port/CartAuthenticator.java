package com.novashop.cart.application.port;

/** cart 独立校验 identity 访问令牌，并只信任 JWT sub 作为用户身份。 */
public interface CartAuthenticator {

    String authenticate(String authorization);
}
