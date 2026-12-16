package com.novashop.payment.application.port;

/** identity 访问令牌吊销名单查询端口。 */
public interface AccessTokenRevocationStore {

    boolean isRevoked(String jti);
}
