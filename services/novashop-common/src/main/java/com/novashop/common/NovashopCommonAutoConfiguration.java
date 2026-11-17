package com.novashop.common;

import com.novashop.common.context.RequestContextFilter;
import com.novashop.common.id.SnowflakeAutoConfiguration;
import com.novashop.common.time.ClockProvider;
import com.novashop.common.web.exception.GlobalExceptionHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * 公共库自动配置。通过 AutoConfiguration.imports 注册到 Spring Boot 自动装配。
 * 业务服务只需引入 novashop-common 依赖即可获得：
 * - 雪花 ID 生成器
 * - 时钟
 * - 全局异常处理
 * - 请求上下文过滤器
 */
@AutoConfiguration
@Import({SnowflakeAutoConfiguration.class, GlobalExceptionHandler.class})
public class NovashopCommonAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ClockProvider clockProvider() {
        return new ClockProvider();
    }

    @Bean
    public RequestContextFilter novashopRequestContextFilter() {
        return new RequestContextFilter();
    }
}
