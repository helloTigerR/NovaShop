package com.novashop.identity.application.command;

import lombok.Builder;
import lombok.Data;

/** 注册命令（应用层输入）。 */
@Data
@Builder
public class RegisterCommand {
    private String username;
    private String phone;
    private String password;
    private String nickname;
}
