package com.novashop.payment;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** local profile 下 Spring 上下文可加载（不依赖 PG/Redis/Kafka）。 */
@SpringBootTest
class PaymentApplicationContextTest {

    @Test
    void localProfileLoadsContext() {
    }
}
