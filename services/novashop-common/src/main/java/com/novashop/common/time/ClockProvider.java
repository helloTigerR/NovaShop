package com.novashop.common.time;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

/**
 * 可注入时钟，方便测试时固定时间。
 * 业务代码禁止直接调用 {@code LocalDateTime.now()} / {@code Instant.now()}，
 * 必须通过本 Clock 获取当前时间，保证"现在"可被测试替换。
 */
public class ClockProvider {

    private final Clock clock;

    public ClockProvider() {
        this(Clock.system(ZoneId.of("UTC")));
    }

    public ClockProvider(Clock clock) {
        this.clock = clock;
    }

    public Instant now() {
        return Instant.now(clock);
    }

    public long epochMilli() {
        return clock.millis();
    }
}
