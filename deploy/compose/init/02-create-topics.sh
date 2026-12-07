#!/bin/bash
# =============================================================================
# 初始化 Kafka：创建 8 个 Topic（7 业务 + 1 DLQ），对齐 docs/05 §5.2。
# dev 单节点 KRaft：replication-factor=1（prod 必须 ≥3，见 docs/11 §4.8）。
# =============================================================================
set -euo pipefail

BROKERS="${KAFKA_BROKERS:-kafka:9092}"

create_topic() {
  local topic="$1" partitions="$2"
  if kafka-topics.sh --bootstrap-server "$BROKERS" --describe --topic "$topic" >/dev/null 2>&1; then
    echo "[init-topic] exists   $topic"
  else
    kafka-topics.sh --bootstrap-server "$BROKERS" --create \
      --topic "$topic" --partitions "$partitions" --replication-factor 1
    echo "[init-topic] created  $topic (partitions=$partitions)"
  fi
}

create_topic "novashop.order.order.created.v1"            12
create_topic "novashop.order.order.paid.v1"               12
create_topic "novashop.order.order.closed.v1"             12
create_topic "novashop.payment.payment.succeeded.v1"      12
create_topic "novashop.inventory.stock.reserved.v1"       12
create_topic "novashop.catalog.product.changed.v1"        6
create_topic "novashop.catalog.product.changed.v1.dlq"    6
create_topic "novashop.identity.user.registered.v1"       6

echo "[init-topic] done: 8 topics ready"
