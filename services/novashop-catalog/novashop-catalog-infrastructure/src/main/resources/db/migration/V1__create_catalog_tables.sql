-- =============================================================================
-- catalog 服务表结构（商品域，docs/06）
-- 库：catalog
-- 约定：
--   * 金额一律用"分"存储（bigint），禁止浮点；
--   * products.version 为乐观锁版本号，同时作为 search 索引幂等/乱序丢弃依据；
--   * 删除为软删除（status=DELETED + deleted_at），详情查询过滤已删除。
-- =============================================================================

CREATE TABLE IF NOT EXISTS categories (
    category_id  VARCHAR(32) PRIMARY KEY,
    name         VARCHAR(64) NOT NULL,
    parent_id    VARCHAR(32),
    sort         INT         NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS products (
    product_id   VARCHAR(32)  PRIMARY KEY,
    title        VARCHAR(256) NOT NULL,
    category_id  VARCHAR(32)  NOT NULL,
    status       VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    description  TEXT,
    cover_urls   JSONB        NOT NULL DEFAULT '[]'::jsonb,
    sales_count  INT          NOT NULL DEFAULT 0,
    version      BIGINT       NOT NULL DEFAULT 1,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at   TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_products_category ON products (category_id) WHERE deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_products_status   ON products (status)      WHERE deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS skus (
    sku_id       VARCHAR(48) PRIMARY KEY,
    product_id   VARCHAR(32) NOT NULL REFERENCES products (product_id) ON DELETE CASCADE,
    attributes   JSONB       NOT NULL DEFAULT '{}'::jsonb,
    price_amount BIGINT      NOT NULL CHECK (price_amount >= 0),
    status       VARCHAR(16) NOT NULL DEFAULT 'ON_SALE'
);

CREATE INDEX IF NOT EXISTS idx_skus_product ON skus (product_id);

COMMENT ON COLUMN products.version IS '乐观锁版本号；search 以此做幂等与乱序丢弃';
COMMENT ON COLUMN skus.price_amount IS '单价（分）';

-- -----------------------------------------------------------------------------
-- Outbox（与 identity 同构）：商品变更与业务写入同事务。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS outbox_event (
    id             BIGSERIAL    PRIMARY KEY,
    event_id       VARCHAR(32)  NOT NULL,
    event_type     VARCHAR(96)  NOT NULL,
    aggregate_id   VARCHAR(32)  NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'NEW',
    retry_count    INT          NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_outbox_event_id ON outbox_event (event_id);
CREATE INDEX IF NOT EXISTS idx_outbox_status_id      ON outbox_event (status, id);

-- -----------------------------------------------------------------------------
-- 种子数据：TC-02 商品详情 / TC-03 搜索 依赖。
-- 类目：数码(20001) → 耳机(20002)；另有 手机数码配件(20003) 便于列表过滤断言。
-- -----------------------------------------------------------------------------
INSERT INTO categories (category_id, name, parent_id, sort) VALUES
    ('20001', '数码', NULL, 1),
    ('20002', '耳机', '20001', 1),
    ('20003', '音箱', '20001', 2)
ON CONFLICT (category_id) DO NOTHING;

-- 种子商品 10001：无线降噪耳机，ON_SALE，2 个 SKU（黑/白）
INSERT INTO products (product_id, title, category_id, status, description, cover_urls,
                      sales_count, version, created_at, updated_at)
VALUES ('10001', '无线降噪耳机', '20002', 'ON_SALE', '主动降噪，续航 30 小时',
        '["https://cdn.novashop.example.com/p/10001-a.jpg"]'::jsonb,
        1234, 1, '2026-11-01T00:00:00Z', '2026-11-01T00:00:00Z')
ON CONFLICT (product_id) DO NOTHING;

INSERT INTO skus (sku_id, product_id, attributes, price_amount, status) VALUES
    ('10001-1', '10001', '{"color":"黑色"}'::jsonb, 9950, 'ON_SALE'),
    ('10001-2', '10001', '{"color":"白色"}'::jsonb, 10950, 'ON_SALE')
ON CONFLICT (sku_id) DO NOTHING;

-- 种子商品 10002：便携蓝牙音箱，用于列表分页与关键词过滤
INSERT INTO products (product_id, title, category_id, status, description, cover_urls,
                      sales_count, version, created_at, updated_at)
VALUES ('10002', '便携蓝牙音箱', '20003', 'ON_SALE', 'IPX7 防水，360 度环绕声',
        '["https://cdn.novashop.example.com/p/10002-a.jpg"]'::jsonb,
        568, 1, '2026-11-01T00:00:00Z', '2026-11-01T00:00:00Z')
ON CONFLICT (product_id) DO NOTHING;

INSERT INTO skus (sku_id, product_id, attributes, price_amount, status) VALUES
    ('10002-1', '10002', '{"color":"红色"}'::jsonb, 7990, 'ON_SALE')
ON CONFLICT (sku_id) DO NOTHING;

-- 种子商品的 CREATED 事件：search 服务消费者组 from-beginning 即可据此建立初始索引，
-- 无需额外的全量 reindex 接口。event_id 固定且唯一，重复执行迁移不会重复插入。
INSERT INTO outbox_event (event_id, event_type, aggregate_id, payload, status, created_at)
SELECT '01JSEED0000000000000CAT001', 'novashop.catalog.product.changed.v1', '10001',
       '{"specversion":"1.0","id":"01JSEED0000000000000CAT001","source":"novashop.catalog",
         "type":"novashop.catalog.product.changed.v1","subject":"products/10001",
         "time":"2026-11-01T00:00:00Z","datacontenttype":"application/json",
         "traceparent":"00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
         "data":{"productId":"10001","version":1,"changeType":"CREATED","title":"无线降噪耳机",
                 "categoryId":"20002","status":"ON_SALE","minPriceAmount":9950,
                 "coverUrl":"https://cdn.novashop.example.com/p/10001-a.jpg",
                 "salesCount":1234,"changedAt":"2026-11-01T00:00:00Z"}}'::jsonb,
       'NEW', now()
WHERE NOT EXISTS (SELECT 1 FROM outbox_event WHERE event_id = '01JSEED0000000000000CAT001');

INSERT INTO outbox_event (event_id, event_type, aggregate_id, payload, status, created_at)
SELECT '01JSEED0000000000000CAT002', 'novashop.catalog.product.changed.v1', '10002',
       '{"specversion":"1.0","id":"01JSEED0000000000000CAT002","source":"novashop.catalog",
         "type":"novashop.catalog.product.changed.v1","subject":"products/10002",
         "time":"2026-11-01T00:00:00Z","datacontenttype":"application/json",
         "traceparent":"00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
         "data":{"productId":"10002","version":1,"changeType":"CREATED","title":"便携蓝牙音箱",
                 "categoryId":"20003","status":"ON_SALE","minPriceAmount":7990,
                 "coverUrl":"https://cdn.novashop.example.com/p/10002-a.jpg",
                 "salesCount":568,"changedAt":"2026-11-01T00:00:00Z"}}'::jsonb,
       'NEW', now()
WHERE NOT EXISTS (SELECT 1 FROM outbox_event WHERE event_id = '01JSEED0000000000000CAT002');
