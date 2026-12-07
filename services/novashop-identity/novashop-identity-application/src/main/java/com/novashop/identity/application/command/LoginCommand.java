package com.novashop.identity.application.command;

import lombok.Builder;
import lombok.Data;

/** 登录命令。principal 为用户名或手机号。 */
@Data
@Builder
public class LoginCommand {
    private String principal;
    private String password;
}
