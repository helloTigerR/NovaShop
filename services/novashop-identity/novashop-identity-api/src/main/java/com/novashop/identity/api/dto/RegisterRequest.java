package com.novashop.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 注册请求。对应 contracts/openapi/identity.yaml RegisterRequest。 */
@Data
public class RegisterRequest {

    @NotBlank(message = "username 不能为空")
    @Size(min = 3, max = 32, message = "username 长度 3-32")
    @Pattern(regexp = "^[a-zA-Z0-9_]+$", message = "username 仅允许字母数字下划线")
    private String username;

    @NotBlank(message = "phone 不能为空")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @NotBlank(message = "password 不能为空")
    @Size(min = 8, max = 64, message = "password 长度 8-64")
    private String password;

    @Size(max = 32, message = "nickname 最长 32")
    private String nickname;
}
