package com.novashop.identity.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.identity.api.dto.LoginRequest;
import com.novashop.identity.api.dto.RegisterRequest;
import com.novashop.identity.api.dto.TokenResponse;
import com.novashop.identity.api.dto.UserView;
import com.novashop.identity.application.command.LoginCommand;
import com.novashop.identity.application.command.RegisterCommand;
import com.novashop.identity.application.handler.LoginHandler;
import com.novashop.identity.application.handler.LogoutHandler;
import com.novashop.identity.application.handler.RefreshTokenHandler;
import com.novashop.identity.application.handler.RegisterHandler;
import com.novashop.identity.application.handler.UserQueryHandler;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 认证与用户 REST 控制器，逐端点对应 contracts/openapi/identity.yaml。
 * 鉴权方式：Bearer 访问令牌，由本服务自签发并自校验（含吊销名单）。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class IdentityController {

    private final RegisterHandler registerHandler;
    private final LoginHandler loginHandler;
    private final RefreshTokenHandler refreshTokenHandler;
    private final LogoutHandler logoutHandler;
    private final UserQueryHandler userQueryHandler;

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TokenResponse> register(@Valid @RequestBody RegisterRequest request) {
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
        LoginCommand cmd = LoginCommand.builder()
                .principal(request.getPrincipal())
                .password(request.getPassword())
                .build();
        return ApiResponse.ok(loginHandler.handle(cmd));
    }

    @PostMapping("/auth/refresh")
    public ApiResponse<TokenResponse> refresh(@RequestBody Map<String, String> body) {
        String refreshToken = body.get("refreshToken");
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "刷新令牌无效或已过期");
        }
        return ApiResponse.ok(refreshTokenHandler.handle(refreshToken));
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        logoutHandler.handle(bearerToken(authorization));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users/me")
    public ApiResponse<UserView> me(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ApiResponse.ok(userQueryHandler.me(bearerToken(authorization)));
    }

    @GetMapping("/users/{userId}")
    public ApiResponse<UserView> getUser(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable String userId) {
        return ApiResponse.ok(userQueryHandler.byId(bearerToken(authorization), userId));
    }

    private static String bearerToken(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "缺少 Bearer 访问令牌");
        }
        return authorization.substring(7).trim();
    }
}
