package com.novashop.catalog.application.port;

import com.novashop.catalog.domain.model.Product;

/** 商品变更事件发布端口（Outbox + Kafka；local 为 no-op）。 */
public interface ProductEventPublisher {

    /** novashop.catalog.product.changed.v1，与业务写入同事务。 */
    void publishProductChanged(Product product, ChangeType changeType);

    /** 变更类型，与 contracts/events/schemas/catalog.product.changed.v1.json 对齐。 */
    enum ChangeType {
        CREATED,
        UPDATED,
        DELETED
    }
}
