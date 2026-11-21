package com.novashop.identity.api.dto;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/** 用户公开视图。对应 contracts/openapi/identity.yaml UserView。 */
@Data
@Builder
public class UserView {
    private String userId;
    private String username;
    private String phone;
    private String nickname;
    private String avatarUrl;
    private Instant createdAt;
}
