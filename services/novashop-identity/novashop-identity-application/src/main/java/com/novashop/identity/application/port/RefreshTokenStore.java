package com.novashop.identity.application.port;

import java.time.Duration;

/**
 * 刷新令牌与访问令牌吊销名单存储端口。
 * docker/prod 用 Redis 实现；local 用内存实现。
 */
public interface RefreshTokenStore {

    /** 生成并保存刷新令牌（不透明随机串），有效期 30 天。 */
    String issue(String userId);

    /**
     * 消费刷新令牌：单次有效，校验成功后立即删除旧令牌。
     *
     * @return 对应的 userId
     * @throws com.novashop.common.web.exception.BusinessException 令牌不存在或已使用（IDN-2001）
     */
    String consume(String refreshToken);

    /** 将访问令牌 jti 写入吊销名单，直到其自然过期。 */
    void revokeAccessToken(String jti, Duration ttl);

    boolean isAccessTokenRevoked(String jti);
}
