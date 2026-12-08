CREATE TABLE IF NOT EXISTS orders (
    order_id         VARCHAR(32) PRIMARY KEY,
    user_id          VARCHAR(64) NOT NULL,
    idempotency_key  VARCHAR(64) NOT NULL,
    request_hash     VARCHAR(64) NOT NULL,
    status           VARCHAR(32) NOT NULL,
    total_amount     BIGINT      NOT NULL CHECK (total_amount >= 0),
    payable_amount   BIGINT      NOT NULL CHECK (payable_amount >= 0),
    currency         VARCHAR(3)  NOT NULL,
    address_id       VARCHAR(64) NOT NULL,
    remark           VARCHAR(256),
    reservation_id   VARCHAR(64),
    close_reason     VARCHAR(32),
    created_at       TIMESTAMPTZ NOT NULL,
    expire_at        TIMESTAMPTZ NOT NULL,
    version          BIGINT      NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_orders_user_idempotency
    ON orders (user_id, idempotency_key);
CREATE INDEX IF NOT EXISTS idx_orders_user_created
    ON orders (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS order_items (
    id                BIGSERIAL PRIMARY KEY,
    order_id          VARCHAR(32)  NOT NULL,
    sku_id            VARCHAR(48)  NOT NULL,
    sku_name          VARCHAR(256) NOT NULL,
    quantity          INT          NOT NULL CHECK (quantity > 0),
    unit_price_amount BIGINT       NOT NULL CHECK (unit_price_amount >= 0)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_order_items_order_sku
    ON order_items (order_id, sku_id);
CREATE INDEX IF NOT EXISTS idx_order_items_order
    ON order_items (order_id);

CREATE TABLE IF NOT EXISTS outbox_event (
    id             BIGSERIAL   PRIMARY KEY,
    event_id       VARCHAR(32) NOT NULL,
    aggregate_type VARCHAR(32) NOT NULL,
    aggregate_id   VARCHAR(32) NOT NULL,
    event_type     VARCHAR(96) NOT NULL,
    payload        JSONB       NOT NULL,
    status         VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    retry_count    INT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL,
    published_at   TIMESTAMPTZ
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_order_outbox_event_id ON outbox_event (event_id);
CREATE INDEX IF NOT EXISTS idx_order_outbox_status_id ON outbox_event (status, id);
