package com.novashop.identity.api.dto;

import lombok.Builder;
import lombok.Data;

/** 令牌对。对应 contracts/openapi/identity.yaml TokenPair。 */
@Data
@Builder
public class TokenResponse {
    private String accessToken;
    private String refreshToken;
    private String tokenType;
    private long expiresIn;
}
