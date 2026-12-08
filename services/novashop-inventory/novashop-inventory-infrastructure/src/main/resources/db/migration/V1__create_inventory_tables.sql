CREATE TABLE IF NOT EXISTS stocks (
    sku_id     VARCHAR(48) PRIMARY KEY,
    available  INT NOT NULL CHECK (available >= 0),
    reserved   INT NOT NULL DEFAULT 0 CHECK (reserved >= 0)
);

CREATE TABLE IF NOT EXISTS stock_reservations (
    reservation_id VARCHAR(32) PRIMARY KEY,
    order_id       VARCHAR(32) NOT NULL UNIQUE,
    request_hash   VARCHAR(64) NOT NULL,
    status         VARCHAR(16) NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL,
    expire_at      TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS stock_reservation_items (
    reservation_id VARCHAR(32) NOT NULL REFERENCES stock_reservations (reservation_id),
    sku_id         VARCHAR(48) NOT NULL REFERENCES stocks (sku_id),
    quantity       INT NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (reservation_id, sku_id)
);

CREATE INDEX IF NOT EXISTS idx_stock_reservations_expire_at
    ON stock_reservations (expire_at);

INSERT INTO stocks (sku_id, available, reserved) VALUES
    ('10001-1', 1000, 0),
    ('10001-2', 1000, 0),
    ('10002-1', 1000, 0)
ON CONFLICT (sku_id) DO NOTHING;
