package com.novashop.catalog.infrastructure.outbox;

import com.novashop.catalog.application.port.ProductEventPublisher;
import com.novashop.catalog.domain.model.Product;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** local profile：无 Kafka，仅记录日志。 */
@Slf4j
@Component
@Profile("local")
public class NoopProductEventPublisher implements ProductEventPublisher {

    @Override
    public void publishProductChanged(Product product, ChangeType changeType) {
        log.info("[local] skip event publish: {} productId={} version={}",
                changeType, product.getProductId(), product.getVersion());
    }
}
