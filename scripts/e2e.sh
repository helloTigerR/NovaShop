#!/usr/bin/env bash
# =============================================================================
# E2E 端到端用例入口（docs/08 §7，TC-01..TC-15）。
#
# 骨架阶段（M2）：15 条业务用例依赖真实业务实现（登录→加购→下单→支付→通知链路），
# 当前服务为内存仓储骨架，未实现垂直切片，故此处诚实标注 NOT IMPLEMENTED，
# 不执行、不伪装通过。待 M1 续各服务垂直切片落地后，在此实现 TC-01..TC-15。
#
# 退出码：0 = 已确认未实现（骨架阶段预期）；不返回 40 以免 CI 误判骨架失败。
# =============================================================================
set -uo pipefail
MODE="${1:-compose}"
PROFILE="${2:-core}"

cat <<'EOF'
NovaShop E2E (docs/08 §7, TC-01..TC-15)
STATUS: NOT IMPLEMENTED (skeleton stage)

原因：当前为 M1 服务骨架（内存仓储、无 JPA/Kafka/gRPC 真实实现），TC-01..TC-15
依赖的业务链路（登录→商品→加购→下单→支付→通知→搜索同步）尚未落地。

启用前置（待 M1 续 / 后续阶段）：
  - identity 注册/登录 + JWT 签发           → TC-01
  - catalog 商品 CRUD + 缓存                 → TC-02/TC-14
  - search CDC 同步 + 检索                  → TC-03
  - cart Redis 增删改查                     → TC-04
  - order 下单 Saga + 幂等                  → TC-05/TC-06/TC-07
  - payment 回调验签 + 幂等                 → TC-08/TC-09
  - 限流/熔断（APISIX/Sentinel）            → TC-10/TC-11
  - notification 事件消费                   → TC-12
  - OTel 全链路埋点                         → TC-13
  - Minikube 滚动发布                       → TC-15

mode=compose 不适用 TC-15（仅 Minikube）。
EOF
exit 0
