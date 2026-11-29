-- =============================================================================
-- 初始化 PostgreSQL：创建 9 个业务库 + nacos 治理库（幂等）。
-- 归属见 docs/06 §1。一服务一库，禁止跨库直连（docs/05 §1.1）。
-- 注：bff-web 为聚合层无自有持久化（docs/05 §1.2），仅保留库位兼容配置。
-- =============================================================================

-- 业务库（库名与各服务 application.yml docker profile 的 datasource url 一致）
SELECT 'CREATE DATABASE identity'      WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'identity')\gexec
SELECT 'CREATE DATABASE catalog'       WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'catalog')\gexec
SELECT 'CREATE DATABASE search'        WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'search')\gexec
SELECT 'CREATE DATABASE cart'          WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'cart')\gexec
SELECT 'CREATE DATABASE inventory'     WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'inventory')\gexec
SELECT 'CREATE DATABASE "order"'       WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'order')\gexec
SELECT 'CREATE DATABASE payment'       WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'payment')\gexec
SELECT 'CREATE DATABASE notification'  WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'notification')\gexec
SELECT 'CREATE DATABASE "bff-web"'     WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'bff-web')\gexec

-- 治理库（Nacos 外置持久化，docs/11 §4.1）
SELECT 'CREATE DATABASE nacos'         WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'nacos')\gexec
