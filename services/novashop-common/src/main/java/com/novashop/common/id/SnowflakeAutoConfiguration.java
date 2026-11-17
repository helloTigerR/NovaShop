package com.novashop.common.id;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.InetAddress;

/**
 * 雪花 ID 自动配置。
 * workerId 优先取配置 {@code novashop.snowflake.worker-id}，未配置时取本机 IP 后 10 位。
 */
@Configuration
public class SnowflakeAutoConfiguration {

    @Bean
    @ConfigurationProperties(prefix = "novashop.snowflake")
    public SnowflakeProperties snowflakeProperties() {
        return new SnowflakeProperties();
    }

    @Bean
    public SnowflakeIdGenerator snowflakeIdGenerator(SnowflakeProperties props) {
        long workerId = props.getWorkerId();
        if (workerId < 0) {
            workerId = deriveWorkerIdFromIp();
        }
        return new SnowflakeIdGenerator(workerId);
    }

    private long deriveWorkerIdFromIp() {
        try {
            byte[] ip = InetAddress.getLocalHost().getAddress();
            // 取末两个字节的低 10 位
            int last = ((ip[ip.length - 2] & 0xFF) << 8) | (ip[ip.length - 1] & 0xFF);
            return last & 0x3FF;
        } catch (Exception e) {
            return 1L;
        }
    }

    public static class SnowflakeProperties {
        private long workerId = -1;

        public long getWorkerId() {
            return workerId;
        }

        public void setWorkerId(long workerId) {
            this.workerId = workerId;
        }
    }
}
