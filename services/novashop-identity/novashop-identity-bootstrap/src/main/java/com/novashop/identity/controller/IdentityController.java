package com.novashop.identity.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.identity.api.dto.LoginRequest;
import com.novashop.identity.api.dto.RegisterRequest;
import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.api.dto.UserView;
import com.novashop.identity.application.command.RegisterCommand;
import com.novashop.identity.application.handler.RegisterHandler;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * 认证与用户 REST 控制器。对应 contracts/openapi/identity.yaml。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class IdentityController {

    private final RegisterHandler registerHandler;

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserView> register(@Valid @RequestBody RegisterRequest request) {
        RegisterCommand cmd = RegisterCommand.builder()
                .username(request.getUsername())
                .phone(request.getPhone())
                .password(request.getPassword())
                .nickname(request.getNickname())
                .build();
        return ApiResponse.ok(registerHandler.handle(cmd));
    }

    @PostMapping("/auth/login")
    public ApiResponse<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        // 骨架：跳过密码校验，直接签发 mock token
        return ApiResponse.ok(registerHandler.issueToken("mock-user"));
    }

    @PostMapping("/auth/refresh")
    public ApiResponse<TokenResponse> refresh(@RequestBody java.util.Map<String, String> body) {
        return ApiResponse.ok(registerHandler.issueToken("mock-user"));
    }

    @GetMapping("/users/me")
    public ApiResponse<UserView> me() {
        return ApiResponse.ok(UserView.builder().userId("mock-user").username("demo").build());
    }

    @GetMapping("/users/{userId}")
    public ApiResponse<UserView> getUser(@PathVariable String userId) {
        // 骨架：返回占位，完整实现见 application 查询处理器
        return ApiResponse.ok(UserView.builder().userId(userId).username("demo").build());
    }
}
