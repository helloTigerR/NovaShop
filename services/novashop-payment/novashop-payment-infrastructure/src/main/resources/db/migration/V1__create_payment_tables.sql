CREATE TABLE IF NOT EXISTS payments (
    payment_id      VARCHAR(32) PRIMARY KEY,
    order_id        VARCHAR(32) NOT NULL,
    user_id         VARCHAR(64),
    idempotency_key VARCHAR(64),
    amount          BIGINT,
    currency        VARCHAR(3),
    channel         VARCHAR(16),
    channel_txn_id  VARCHAR(64),
    status          VARCHAR(16) NOT NULL,
    expire_at       TIMESTAMPTZ,
    succeeded_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    version         BIGINT      NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_payments_order_id ON payments (order_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_payments_channel_txn_id ON payments (channel_txn_id);
CREATE INDEX IF NOT EXISTS idx_payments_user_created ON payments (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS payment_callback_nonce (
    channel    VARCHAR(16) NOT NULL,
    nonce      VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (channel, nonce)
);

CREATE INDEX IF NOT EXISTS idx_payment_callback_nonce_created ON payment_callback_nonce (created_at);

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

CREATE UNIQUE INDEX IF NOT EXISTS uk_payment_outbox_event_id ON outbox_event (event_id);
CREATE INDEX IF NOT EXISTS idx_payment_outbox_status_id ON outbox_event (status, id);
