-- =============================================================================
-- identity 服务表结构（对应 docs/06 数据存储层设计，用户与凭证域）
-- 库：identity（由 deploy/compose/init/01-create-databases.sql 创建）
-- 约定：
--   * user_id 使用雪花 ID 的字符串形式，与 contracts/openapi/identity.yaml 一致；
--   * 用户名 / 手机号全局唯一，作为注册幂等的天然约束（重复注册由唯一索引兜底为 409）；
--   * 密码仅保存 BCrypt 哈希，禁止明文。
-- =============================================================================

CREATE TABLE IF NOT EXISTS users (
    user_id        VARCHAR(32)  PRIMARY KEY,
    username       VARCHAR(32)  NOT NULL,
    phone          VARCHAR(16)  NOT NULL,
    password_hash  VARCHAR(64)  NOT NULL,
    nickname       VARCHAR(32),
    avatar_url     VARCHAR(255),
    status         VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_users_username ON users (username);
CREATE UNIQUE INDEX IF NOT EXISTS uk_users_phone    ON users (phone);

COMMENT ON TABLE  users              IS '用户账号与凭证';
COMMENT ON COLUMN users.password_hash IS 'BCrypt 哈希，禁止明文';
COMMENT ON COLUMN users.status        IS 'ACTIVE / DISABLED';

-- -----------------------------------------------------------------------------
-- Outbox：与业务写入同事务落库，由后台 relay 投递 Kafka，保证至少一次。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS outbox_event (
    id             BIGSERIAL    PRIMARY KEY,
    event_id       VARCHAR(32)  NOT NULL,            -- ULID，消费去重键
    event_type     VARCHAR(96)  NOT NULL,            -- novashop.identity.user.registered.v1
    aggregate_id   VARCHAR(32)  NOT NULL,            -- user_id
    payload        JSONB        NOT NULL,            -- 完整 CloudEvents 信封
    status         VARCHAR(16)  NOT NULL DEFAULT 'NEW',  -- NEW / PUBLISHED / FAILED
    retry_count    INT          NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_outbox_event_id ON outbox_event (event_id);
CREATE INDEX IF NOT EXISTS idx_outbox_status_id      ON outbox_event (status, id);

COMMENT ON TABLE outbox_event IS '事务性发件箱，保证注册与事件发布的原子性';

-- -----------------------------------------------------------------------------
-- 种子用户：E2E TC-01 登录用例依赖（docs/08 §7）。
-- 密码 P@ssw0rd123 的 BCrypt 哈希；userId 固定便于断言。
-- -----------------------------------------------------------------------------
INSERT INTO users (user_id, username, phone, password_hash, nickname, status)
VALUES ('1839201938472910001',
        'zhangsan',
        '13800138000',
        '$2a$10$mKtvenq1rkUn0lDUC5OP6eDEDvSGYjUb6eCrPMR7oKjXgOPdjVhlC',
        '张三',
        'ACTIVE')
ON CONFLICT (user_id) DO NOTHING;
