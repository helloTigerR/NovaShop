package com.novashop.order.application.port;

/** identity 访问令牌吊销名单查询端口。 */
public interface AccessTokenRevocationStore {

    boolean isRevoked(String jti);
}
