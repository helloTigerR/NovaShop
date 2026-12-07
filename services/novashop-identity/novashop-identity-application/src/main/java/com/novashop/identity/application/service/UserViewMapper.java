package com.novashop.identity.application.service;

import com.novashop.identity.api.dto.UserView;
import com.novashop.identity.domain.model.User;

/** 领域聚合 → 对外视图。手机号按契约脱敏（138****8000）。 */
public final class UserViewMapper {

    private UserViewMapper() {
    }

    public static UserView toView(User user) {
        return UserView.builder()
                .userId(user.getUserId())
                .username(user.getUsername())
                .phone(maskPhone(user.getPhone()))
                .nickname(user.getNickname())
                .avatarUrl(user.getAvatarUrl())
                .createdAt(user.getCreatedAt())
                .build();
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() != 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}
