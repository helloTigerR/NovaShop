package com.novashop.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 认证与用户服务 启动类。
 * EnableScheduling 用于 Outbox 中继定时投递（仅 docker profile 存在该 Bean）。
 */
@EnableScheduling
@SpringBootApplication
public class IdentityApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityApplication.class, args);
    }
}
