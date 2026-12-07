#!/usr/bin/env bash
# =============================================================================
# 等待 compose 全部服务就绪（docs/08 §3.2：轮询健康端点，不得固定 sleep）。
# 用法：bash scripts/wait-ready.sh <PROFILE> <TIMEOUT_SECONDS>
# 退出码：0 全部就绪；21 超时。
# =============================================================================
set -uo pipefail

PROFILE="${1:-core}"
TIMEOUT="${2:-600}"
COMPOSE_FILE="deploy/compose/docker-compose.yml"
DC="docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE --profile $PROFILE"

# 需要 healthy 的常驻服务；init 为一次性 Job（单独判定 ExitCode）
SERVICES=(bff-web order identity catalog search cart inventory payment notification \
          postgres redis kafka opensearch nacos apisix nginx)

deadline=$((SECONDS + TIMEOUT))
last_report=0

while [ $SECONDS -lt $deadline ]; do
  # 拉取 compose 状态为 JSON（需 -a 才能看到已退出的 init 一次性 Job）
  state=$($DC ps -a --format json 2>/dev/null | python3 -c '
import sys, json
want = set("'"${SERVICES[*]}"'".split())
healthy = set()
init_ok = False
missing = []
for line in sys.stdin:
    line = line.strip()
    if not line:
        continue
    try:
        o = json.loads(line)
    except Exception:
        continue
    svc = o.get("Service")
    state = o.get("State")
    health = o.get("Health")
    if svc == "init":
        if state == "exited" and o.get("ExitCode") == 0:
            init_ok = True
        continue
    if svc in want:
        if state == "running" and health == "healthy":
            healthy.add(svc)
for s in want:
    if s not in healthy:
        missing.append(s)
print("READY" if (not missing and init_ok) else "WAIT")
print("healthy=" + str(len(healthy)) + "/" + str(len(want)) + " init=" + ("ok" if init_ok else "pending"))
print("missing=" + ",".join(missing) if missing else "missing=none")
')
  status=$(echo "$state" | head -1)
  if [ "$status" = "READY" ]; then
    echo "[wait-ready] ALL READY ($(echo "$state" | sed -n '2p'))"
    exit 0
  fi
  # 每 ~10s 汇报一次进度
  if [ $((SECONDS - last_report)) -ge 10 ]; then
    echo "[wait-ready] ... $(echo "$state" | sed -n '2p') $(echo "$state" | sed -n '3p')"
    last_report=$SECONDS
  fi
  sleep 3
done

echo "[wait-ready] TIMEOUT after ${TIMEOUT}s" >&2
echo "[wait-ready] 未就绪服务诊断：" >&2
$DC ps >&2
exit 21
