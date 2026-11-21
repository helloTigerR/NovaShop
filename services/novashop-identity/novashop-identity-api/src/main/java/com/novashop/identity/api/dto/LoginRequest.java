package com.novashop.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 登录请求。对应 contracts/openapi/identity.yaml LoginRequest。 */
@Data
public class LoginRequest {
    @NotBlank(message = "principal 不能为空")
    private String principal;

    @NotBlank(message = "password 不能为空")
    private String password;
}
