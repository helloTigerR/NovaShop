#!/bin/bash
# =============================================================================
# init Job 入口：等 PG → 建库 → 等 Kafka → 建 topic → 退出 0。
# 幂等：重复执行不报错（SQL / topic 均带 if-not-exists）。
# =============================================================================
set -euo pipefail

PG_HOST="${PG_HOST:-postgres}"
PG_USER="${PG_USER:-postgres}"
KAFKA_BROKERS="${KAFKA_BROKERS:-kafka:9092}"
RETRY_INTERVAL=2
MAX_WAIT=120

wait_for() {
  local name="$1"; shift
  local waited=0
  echo "[init] waiting for $name ..."
  until "$@"; do
    sleep "$RETRY_INTERVAL"
    waited=$((waited + RETRY_INTERVAL))
    if [ "$waited" -ge "$MAX_WAIT" ]; then
      echo "[init] ERROR: timed out waiting for $name after ${MAX_WAIT}s" >&2
      exit 1
    fi
  done
  echo "[init] $name ready"
}

# 1. PostgreSQL 就绪
wait_for "postgres" pg_isready -h "$PG_HOST" -U "$PG_USER"

# 2. 创建 9 业务库 + nacos 库
echo "[init] creating databases ..."
psql -h "$PG_HOST" -U "$PG_USER" -v ON_ERROR_STOP=1 -f /init/01-create-databases.sql

# 3. Kafka 就绪
wait_for "kafka" kafka-broker-api-versions.sh --bootstrap-server "$KAFKA_BROKERS"

# 4. 创建 topic
bash /init/02-create-topics.sh

echo "[init] ALL DONE"
