#!/usr/bin/env bash
# =============================================================================
# NovaShop 五级状态校验（docs/08 §6）。
# 用法：bash scripts/verify.sh <MODE> <PROFILE>
#
# 骨架阶段真实可达范围（与用户确认的 M2 范围）：
#   L1 编排状态   — 真实校验
#   L2 进程与探针 — 真实校验
#   L3 依赖连通   — 真实校验（PG / Redis / Kafka / OpenSearch）
#   L4 配置与安全 — SKIPPED：骨架无 Nacos 配置加载与 config-version，待垂直切片 + M4
#   L5 业务可用   — identity / catalog / search / cart / checkout / payment 垂直切片真实校验；
#                   其余服务仍为骨架，业务用例 TC-10..TC-15 未启用
# 任一级（L1-L3）失败即停止并输出诊断（docs/08 §6）。
# 退出码：0 = L1-L3 全通过；30 = 校验失败。
# =============================================================================
set -uo pipefail

MODE="${1:-compose}"
PROFILE="${2:-core}"
COMPOSE_FILE="deploy/compose/docker-compose.yml"
DC="docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE --profile $PROFILE"

# 只读取 PG_USER；不要 source 整份 .env（其中 RSA 私钥/公钥为多行文本，不是 shell 脚本）
ENV_FILE="deploy/compose/.env"
PG_USER="${PG_USER:-postgres}"
if [ -f "$ENV_FILE" ]; then
  while IFS='=' read -r key value; do
    if [ "$key" = "PG_USER" ]; then
      PG_USER="$value"
    fi
  done < "$ENV_FILE"
fi

mkdir -p logs
TS=$(date +%Y%m%dT%H%M)
LOG="logs/verify-${TS}.log"

# 业务服务：name port 是否要求 db/redis 组件（bff-web 为聚合层无持久化）
# 格式："name:port:need_components(1/0)"
BUSINESS=(
  "bff-web:8080:0"
  "order:8081:1"
  "identity:8082:1"
  "catalog:8083:1"
  "search:8084:1"
  "cart:8085:1"
  "inventory:8086:1"
  "payment:8087:1"
  "notification:8088:1"
)
EXPECTED_DBS=(identity catalog search cart inventory order payment notification bff-web nacos)
EXPECTED_TOPICS=(
  novashop.order.order.created.v1
  novashop.order.order.paid.v1
  novashop.order.order.closed.v1
  novashop.payment.payment.succeeded.v1
  novashop.inventory.stock.reserved.v1
  novashop.catalog.product.changed.v1
  novashop.catalog.product.changed.v1.dlq
  novashop.identity.user.registered.v1
)
HEALTHY_SERVICES=(bff-web order identity catalog search cart inventory payment notification \
                  postgres redis kafka opensearch nacos apisix nginx)

fail=0
level_fail() { echo "  [FAIL] $1" >&2; fail=1; }
level_pass() { echo "  [OK]   $1"; }

run_level() {
  local name="$1"; shift
  echo "--- $name ---"
  "$@"
}

# ---------------------------------------------------------------------------
# L1 编排状态
# ---------------------------------------------------------------------------
l1() {
  local out
  out=$($DC ps -a --format json 2>/dev/null | python3 -c '
import sys, json
want = set("'"${HEALTHY_SERVICES[*]}"'".split())
healthy=set(); running=set(); init_ok=False; present=set()
for line in sys.stdin:
    line=line.strip()
    if not line: continue
    try: o=json.loads(line)
    except: continue
    svc=o.get("Service"); present.add(svc)
    if svc=="init":
        if o.get("State")=="exited" and o.get("ExitCode")==0: init_ok=True
        continue
    if svc in want:
        if o.get("State")=="running": running.add(svc)
        if o.get("Health")=="healthy": healthy.add(svc)
missing=[s for s in want if s not in present]
not_running=[s for s in want if s in present and s not in running]
not_healthy=[s for s in want if s in running and s not in healthy]
init_s = "ok" if init_ok else "FAIL"
print("present=" + str(len(present)) + " healthy=" + str(len(healthy)) + "/" + str(len(want)) + " init=" + init_s)
print("missing="+(",".join(missing) if missing else "none"))
print("not_running="+(",".join(not_running) if not_running else "none"))
print("not_healthy="+(",".join(not_healthy) if not_healthy else "none"))
print("PASS" if (not missing and not not_running and not not_healthy and init_ok) else "FAIL")
')
  local summary detail
  summary=$(echo "$out" | sed -n '1p')
  echo "  $summary"
  if [ "$(echo "$out" | tail -1)" != "PASS" ]; then
    echo "$out" | sed -n '2,4p' | sed 's/^/  /'
    return 1
  fi
  return 0
}

# ---------------------------------------------------------------------------
# L2 进程与探针
# ---------------------------------------------------------------------------
l2() {
  local up=0 total=${#BUSINESS[@]}
  for entry in "${BUSINESS[@]}"; do
    IFS=':' read -r name port needcomp <<< "$entry"
    local body
    body=$($DC exec -T "$name" wget -qO- "http://localhost:${port}/actuator/health/readiness" 2>/dev/null) || { level_fail "$name readiness 不可达"; continue; }
    if ! echo "$body" | grep -q '"status":"UP"'; then
      level_fail "$name readiness 非 UP: $body"; continue
    fi
    # 完整 health 状态（组件明细因 show-details=when_authorized 不对外暴露，
    # 具体依赖连通性由 L3 直接探测 PG/Redis/Kafka 验证，故此处只校验整体 UP）。
    local full
    full=$($DC exec -T "$name" wget -qO- "http://localhost:${port}/actuator/health" 2>/dev/null) || { level_fail "$name health 不可达"; continue; }
    if ! echo "$full" | grep -q '"status":"UP"'; then
      level_fail "$name health 非 UP: $full"; continue
    fi
    up=$((up+1))
  done
  echo "  ${up}/${total} services UP"
  [ "$up" -eq "$total" ]
}

# ---------------------------------------------------------------------------
# L3 依赖连通
# ---------------------------------------------------------------------------
l3() {
  # PG：10 库存在 + SELECT 1
  local dbs ok_dbs=0
  dbs=$($DC exec -T postgres psql -U "$PG_USER" -tAc "SELECT datname FROM pg_database WHERE datistemplate=false ORDER BY 1" 2>/dev/null) || { level_fail "PG 连接失败"; return 1; }
  for db in "${EXPECTED_DBS[@]}"; do
    echo "$dbs" | grep -qx "$db" && ok_dbs=$((ok_dbs+1)) || level_fail "PG 缺少库: $db"
  done
  local sel
  sel=$($DC exec -T postgres psql -U "$PG_USER" -tAc "SELECT 1" 2>/dev/null) || { level_fail "PG SELECT 1 失败"; return 1; }
  [ "$sel" = "1" ] || { level_fail "PG SELECT 1 异常: $sel"; return 1; }

  # Redis：PING PONG
  local rpong
  rpong=$($DC exec -T redis redis-cli ping 2>/dev/null) || { level_fail "Redis 连接失败"; return 1; }
  [ "$rpong" = "PONG" ] || { level_fail "Redis ping 异常: $rpong"; return 1; }

  # Kafka：8 topic 存在
  local topics ok_topics=0
  topics=$($DC exec -T kafka kafka-topics.sh --bootstrap-server localhost:9092 --list 2>/dev/null) || { level_fail "Kafka 连接失败"; return 1; }
  for t in "${EXPECTED_TOPICS[@]}"; do
    echo "$topics" | grep -qx "$t" && ok_topics=$((ok_topics+1)) || level_fail "Kafka 缺少 topic: $t"
  done

  # OpenSearch：集群可访问且非 red
  local os_health os_status os_ok=0
  os_health=$($DC exec -T opensearch curl -fsS "http://localhost:9200/_cluster/health" 2>/dev/null) \
    || { level_fail "OpenSearch 连接失败"; return 1; }
  os_status=$(python3 -c "import sys,json; print(json.load(sys.stdin)['status'])" 2>/dev/null <<<"$os_health")
  if [ "$os_status" = "green" ] || [ "$os_status" = "yellow" ]; then
    os_ok=1
  else
    level_fail "OpenSearch 集群状态异常: ${os_status:-unknown}"
  fi

  echo "  pg=${ok_dbs}/${#EXPECTED_DBS[@]} dbs, redis=PONG, kafka=${ok_topics}/${#EXPECTED_TOPICS[@]} topics, opensearch=${os_status:-unknown}"
  [ "$ok_dbs" -eq "${#EXPECTED_DBS[@]}" ] && [ "$ok_topics" -eq "${#EXPECTED_TOPICS[@]}" ] && [ "$os_ok" -eq 1 ]
}

# ===========================================================================
# 所有输出同时写入终端与日志文件。用 exec 重定向而非管道，保证 exit 语义不被
# 子 shell 吞掉（docs/08 §3.1 要求失败退出码 30 能被 CI 捕获）。
exec > >(tee -a "$LOG") 2>&1
echo "NovaShop Verify Report   mode=${MODE}  profile=${PROFILE}   日志: ${LOG}"
echo ""

# L1
echo "L1 编排状态"
if l1; then echo "L1 编排状态        PASS"; else echo "L1 编排状态        FAIL"; fail=1; fi
echo ""
[ $fail -eq 1 ] && { echo "L1 失败即停止（docs/08 §6）"; exit 30; }

# L2
echo "L2 进程与探针"
if l2; then echo "L2 进程与探针      PASS   $(echo "${BUSINESS[@]}" | wc -w | tr -d ' ')/$(echo "${BUSINESS[@]}" | wc -w | tr -d ' ') services UP"; else echo "L2 进程与探针      FAIL"; fail=1; fi
echo ""
[ $fail -eq 1 ] && { echo "L2 失败即停止（docs/08 §6）"; exit 30; }

# L3
echo "L3 依赖连通"
if l3; then echo "L3 依赖连通        PASS"; else echo "L3 依赖连通        FAIL"; fail=1; fi
echo ""
[ $fail -eq 1 ] && { echo "L3 失败即停止（docs/08 §6）"; exit 30; }

# L4 / L5（骨架阶段按约定 SKIPPED，诚实标注，不假装通过）
echo "L4 配置与安全      SKIPPED"
echo "  原因：骨架服务无 Nacos 配置加载与 config-version（docs/08 §6 L4）。"
echo "        待：M1 续各服务垂直切片接入 Nacos 配置 + M4 密钥/网络策略校验后启用。"
echo ""
# L5 业务可用：已落地的垂直切片做真实校验，其余服务仍为骨架。
echo "L5 业务可用"
L5_BASE="${VERIFY_BASE_URL:-http://127.0.0.1}/api/v1"
L5_PASSED=()
l5_pg() {
  local database="$1" sql="$2"
  $DC exec -T postgres psql -U "$PG_USER" -d "$database" -Atc "$sql" 2>/dev/null
}

# --- identity：登录 + RS256 JWT + users/me ---
L5_LOGIN=$(curl -s --max-time 10 -X POST "$L5_BASE/auth/login" -H 'Content-Type: application/json' \
  -d '{"principal":"zhangsan","password":"P@ssw0rd123"}' 2>/dev/null)
L5_AT=$(python3 -c "import sys,json; print(json.load(sys.stdin)['data']['accessToken'])" 2>/dev/null <<<"$L5_LOGIN")
L5_ME=$(curl -s --max-time 10 "$L5_BASE/users/me" -H "Authorization: Bearer $L5_AT" 2>/dev/null)
L5_USER=$(python3 -c "import sys,json; print(json.load(sys.stdin)['data']['username'])" 2>/dev/null <<<"$L5_ME")
if [ "$L5_USER" = "zhangsan" ]; then
  L5_PASSED+=("identity=登录+JWT+users/me")
else
  echo "  identity FAIL: login=$L5_LOGIN me=$L5_ME"
  echo "  诊断：docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE logs --tail=80 identity"
  fail=1
fi

# --- catalog：商品详情 + 二次请求缓存命中 ---
CAT_HEADERS=$(curl -s -D- -o /tmp/verify-cat.json --max-time 10 "$L5_BASE/products/10001" 2>/dev/null)
CAT_TITLE=$(python3 -c "import sys,json; print(json.load(sys.stdin)['data']['title'])" 2>/dev/null </tmp/verify-cat.json)
CAT_CACHE=$(curl -s -D- -o /dev/null --max-time 10 "$L5_BASE/products/10001" 2>/dev/null \
  | grep -i '^X-Cache:' | tr -d '\r' | awk '{print $2}')
if [ "$CAT_TITLE" = "无线降噪耳机" ] && [ "$CAT_CACHE" = "HIT" ]; then
  L5_PASSED+=("catalog=详情+缓存命中")
else
  echo "  catalog FAIL: title=$CAT_TITLE secondRequestCache=$CAT_CACHE"
  echo "  诊断：docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE logs --tail=80 catalog"
  fail=1
fi

# --- search：种子商品已通过 Kafka 同步到 OpenSearch，真实检索非降级 ---
L5_SEARCH=$(curl -s --max-time 10 -G "$L5_BASE/search" --data-urlencode "q=耳机" 2>/dev/null)
L5_SEARCH_OK=$(python3 -c "import sys,json; d=json.load(sys.stdin); print(not d['degraded'] and any(i['productId']=='10001' for i in d['data']))" 2>/dev/null <<<"$L5_SEARCH")
if [ "$L5_SEARCH_OK" = "True" ]; then
  L5_PASSED+=("search=Kafka索引同步+OpenSearch检索")
else
  echo "  search FAIL: response=$L5_SEARCH"
  echo "  诊断：docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE logs --tail=80 search opensearch"
  fail=1
fi

# --- cart：登录身份加购 + 网关查询 + Redis Hash/TTL + 单条目清理 ---
L5_USER_ID=$(python3 -c "import sys,json; print(json.load(sys.stdin)['data']['userId'])" 2>/dev/null <<<"$L5_ME")
L5_CART_SKU="verify-cart-${TS}"
L5_CART_KEY="verify-${TS}-000000000001"
L5_CART_ADD=$(curl -s --max-time 10 -X PUT "$L5_BASE/cart/items" \
  -H "Authorization: Bearer $L5_AT" -H "Idempotency-Key: $L5_CART_KEY" \
  -H 'Content-Type: application/json' -d "{\"skuId\":\"$L5_CART_SKU\",\"quantity\":1}" 2>/dev/null)
L5_CART_VIEW=$(curl -s --max-time 10 "$L5_BASE/cart/items" -H "Authorization: Bearer $L5_AT" 2>/dev/null)
L5_CART_QTY=$(python3 -c "import sys,json; d=json.load(sys.stdin); print(next(i['quantity'] for i in d['data']['items'] if i['skuId']=='$L5_CART_SKU'))" 2>/dev/null <<<"$L5_CART_VIEW")
L5_CART_HASH=$($DC exec -T redis redis-cli --raw HGET "ns:dev:cart:items:$L5_USER_ID" "$L5_CART_SKU" 2>/dev/null)
L5_CART_HASH_QTY=$(python3 -c "import sys,json; print(json.load(sys.stdin)['qty'])" 2>/dev/null <<<"$L5_CART_HASH")
L5_CART_ITEMS_TTL=$($DC exec -T redis redis-cli --raw TTL "ns:dev:cart:items:$L5_USER_ID" 2>/dev/null)
L5_CART_RECENT_TTL=$($DC exec -T redis redis-cli --raw TTL "ns:dev:cart:recent:$L5_USER_ID" 2>/dev/null)
L5_CART_OK=1
if [ "$L5_CART_QTY" != "1" ] || [ "$L5_CART_HASH_QTY" != "1" ]; then
  L5_CART_OK=0
fi
if ! [[ "$L5_CART_ITEMS_TTL" =~ ^[0-9]+$ ]] || ! [[ "$L5_CART_RECENT_TTL" =~ ^[0-9]+$ ]] \
    || [ "$L5_CART_ITEMS_TTL" -le 0 ] || [ "$L5_CART_RECENT_TTL" -le 0 ]; then
  L5_CART_OK=0
fi
L5_CART_CLEAN=$(curl -s -o /dev/null -w "%{http_code}" --max-time 10 -X DELETE \
  "$L5_BASE/cart/items/$L5_CART_SKU" -H "Authorization: Bearer $L5_AT" 2>/dev/null)
[ "$L5_CART_CLEAN" = "204" ] || L5_CART_OK=0
if [ "$L5_CART_OK" -eq 1 ]; then
  L5_PASSED+=("cart=JWT加购+RedisHash/TTL+清理")
else
  echo "  cart FAIL: add=$L5_CART_ADD view=$L5_CART_VIEW hash=$L5_CART_HASH ttl=${L5_CART_ITEMS_TTL}/${L5_CART_RECENT_TTL} cleanup=$L5_CART_CLEAN"
  echo "  诊断：docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE logs --tail=80 cart redis"
  fail=1
fi

# --- checkout：真实 gRPC 取价/预占 + PG 订单与库存，完成后清理测试数据 ---
L5_ORDER_KEY="verify-order-$(date +%s)-000000000001"
L5_ORDER_BODY='{"items":[{"skuId":"10001-1","quantity":1}],"addressId":"90001","couponId":null,"remark":"verify L5"}'
L5_STOCK_BEFORE=$(l5_pg inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
L5_ORDER_CREATE=$(curl -s --max-time 15 -X POST "$L5_BASE/orders" \
  -H "Authorization: Bearer $L5_AT" -H "Idempotency-Key: $L5_ORDER_KEY" \
  -H 'Content-Type: application/json' -d "$L5_ORDER_BODY" 2>/dev/null)
L5_ORDER_ID=$(python3 -c "import sys,json; print(json.load(sys.stdin)['data']['orderId'])" 2>/dev/null <<<"$L5_ORDER_CREATE")
if [ -z "$L5_ORDER_ID" ]; then
  L5_ORDER_ID=$(l5_pg order "SELECT order_id FROM orders WHERE user_id='${L5_USER_ID}' AND idempotency_key='${L5_ORDER_KEY}'")
fi
L5_ORDER_DB=$(l5_pg order "SELECT status||','||payable_amount FROM orders WHERE order_id='${L5_ORDER_ID}'")
L5_RESERVATION_DB=$(l5_pg inventory "SELECT status FROM stock_reservations WHERE order_id='${L5_ORDER_ID}'")
L5_STOCK_AFTER=$(l5_pg inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
L5_ORDER_OK=1
if [ "$L5_ORDER_DB" != "STOCK_RESERVED,9950" ] || [ "$L5_RESERVATION_DB" != "RESERVED" ]; then
  L5_ORDER_OK=0
fi
if ! [[ "$L5_STOCK_BEFORE" =~ ^[0-9]+$ ]] || [ "$L5_STOCK_AFTER" != "$((L5_STOCK_BEFORE - 1))" ]; then
  L5_ORDER_OK=0
fi
if [ -n "$L5_ORDER_ID" ]; then
  l5_pg inventory "UPDATE stocks s SET available=s.available+i.quantity,reserved=s.reserved-i.quantity FROM stock_reservation_items i JOIN stock_reservations r ON r.reservation_id=i.reservation_id WHERE r.order_id='${L5_ORDER_ID}' AND r.status='RESERVED' AND s.sku_id=i.sku_id" >/dev/null
  l5_pg inventory "DELETE FROM stock_reservation_items WHERE reservation_id IN (SELECT reservation_id FROM stock_reservations WHERE order_id='${L5_ORDER_ID}')" >/dev/null
  l5_pg inventory "DELETE FROM stock_reservations WHERE order_id='${L5_ORDER_ID}'" >/dev/null
  l5_pg order "DELETE FROM outbox_event WHERE aggregate_id='${L5_ORDER_ID}'" >/dev/null
  l5_pg order "DELETE FROM order_items WHERE order_id='${L5_ORDER_ID}'" >/dev/null
  l5_pg order "DELETE FROM orders WHERE order_id='${L5_ORDER_ID}'" >/dev/null
fi
if [ "$L5_ORDER_OK" -eq 1 ]; then
  L5_PASSED+=("checkout=gRPC取价+库存预占+PG订单+清理")
else
  echo "  checkout FAIL: create=$L5_ORDER_CREATE db=$L5_ORDER_DB reservation=$L5_RESERVATION_DB stock=${L5_STOCK_BEFORE}→${L5_STOCK_AFTER}"
  echo "  诊断：docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE logs --tail=80 order inventory catalog"
  fail=1
fi

# --- payment：发起支付 + HMAC 回调 → 支付成功 + 订单 PAID + 库存扣减，完成后清理 ---
L5_PAY_SECRET="${PAYMENT_HMAC_SECRET:-dev-mock-secret}"
if [ -f "$ENV_FILE" ]; then
  while IFS='=' read -r key value; do
    [ "$key" = "PAYMENT_HMAC_SECRET" ] && L5_PAY_SECRET="$value"
  done < "$ENV_FILE"
fi
l5_sign() {
  printf '%s' "${1}|${2}|${3}" | openssl dgst -sha256 -hmac "$L5_PAY_SECRET" 2>/dev/null | awk '{print $NF}'
}
L5_PAY_KEY="verify-pay-$(date +%s)-000000000001"
L5_PAY_BODY='{"items":[{"skuId":"10001-1","quantity":1}],"addressId":"90001","couponId":null,"remark":"verify L5 payment"}'
L5_PAY_BEFORE=$(l5_pg inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
L5_PAY_CREATE=$(curl -s --max-time 15 -X POST "$L5_BASE/orders" \
  -H "Authorization: Bearer $L5_AT" -H "Idempotency-Key: $L5_PAY_KEY" \
  -H 'Content-Type: application/json' -d "$L5_PAY_BODY" 2>/dev/null)
L5_PAY_ORDER_ID=$(python3 -c "import sys,json; print(json.load(sys.stdin)['data']['orderId'])" 2>/dev/null <<<"$L5_PAY_CREATE")
[ -z "$L5_PAY_ORDER_ID" ] && L5_PAY_ORDER_ID=$(l5_pg order "SELECT order_id FROM orders WHERE user_id='${L5_USER_ID}' AND idempotency_key='${L5_PAY_KEY}'")
L5_PAYMENT_ID=""
L5_PAY_OK=1
if [ -n "$L5_PAY_ORDER_ID" ]; then
  L5_PAY_RESP=$(curl -s --max-time 15 -X POST "$L5_BASE/orders/$L5_PAY_ORDER_ID/pay" -H "Authorization: Bearer $L5_AT" 2>/dev/null)
  L5_PAYMENT_ID=$(python3 -c "import sys,json; print(json.load(sys.stdin)['data']['paymentId'])" 2>/dev/null <<<"$L5_PAY_RESP")
fi
if [ -n "$L5_PAYMENT_ID" ]; then
  L5_PAY_TS=$(date +%s)
  L5_PAY_NONCE="verify-${L5_PAY_TS}-${RANDOM}"
  L5_PAY_CB_BODY="{\"channelTxnId\":\"verify-txn-${L5_PAY_TS}\",\"paymentId\":\"$L5_PAYMENT_ID\",\"amount\":9950,\"currency\":\"CNY\",\"status\":\"SUCCESS\",\"paidAt\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\"}"
  L5_PAY_SIG=$(l5_sign "$L5_PAY_TS" "$L5_PAY_NONCE" "$L5_PAY_CB_BODY")
  curl -s --max-time 15 -o /dev/null -X POST "$L5_BASE/payments/callback/MOCK" \
    -H "X-Timestamp: $L5_PAY_TS" -H "X-Nonce: $L5_PAY_NONCE" -H "X-Signature: $L5_PAY_SIG" \
    -H 'Content-Type: application/json' -d "$L5_PAY_CB_BODY" 2>/dev/null
  for ((i=0; i<40; i++)); do
    [ "$(l5_pg order "SELECT status FROM orders WHERE order_id='${L5_PAY_ORDER_ID}'")" = "PAID" ] && break
    sleep 0.5
  done
  L5_PAY_STATUS=$(l5_pg payment "SELECT status FROM payments WHERE payment_id='${L5_PAYMENT_ID}'")
  L5_PAY_ORD=$(l5_pg order "SELECT status FROM orders WHERE order_id='${L5_PAY_ORDER_ID}'")
  L5_PAY_RESERVED=$(l5_pg inventory "SELECT reserved FROM stocks WHERE sku_id='10001-1'")
  L5_PAY_AFTER=$(l5_pg inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
  if [ "$L5_PAY_STATUS" != "SUCCEEDED" ] || [ "$L5_PAY_ORD" != "PAID" ] \
      || [ "$L5_PAY_RESERVED" != "0" ] || [ "$L5_PAY_AFTER" != "$((L5_PAY_BEFORE - 1))" ]; then
    L5_PAY_OK=0
    echo "  payment FAIL: status=$L5_PAY_STATUS order=$L5_PAY_ORD reserved=$L5_PAY_RESERVED available=${L5_PAY_BEFORE}→${L5_PAY_AFTER}"
    echo "  诊断：docker compose --env-file deploy/compose/.env -f $COMPOSE_FILE logs --tail=100 payment order inventory"
    fail=1
  fi
else
  L5_PAY_OK=0
  echo "  payment FAIL: create=$L5_PAY_CREATE pay=$L5_PAY_RESP"
  fail=1
fi
if [ -n "$L5_PAY_ORDER_ID" ]; then
  l5_pg inventory "UPDATE stocks s SET available=s.available+i.quantity FROM stock_reservation_items i JOIN stock_reservations r ON r.reservation_id=i.reservation_id WHERE r.order_id='${L5_PAY_ORDER_ID}' AND s.sku_id=i.sku_id" >/dev/null
  l5_pg inventory "DELETE FROM stock_reservation_items WHERE reservation_id IN (SELECT reservation_id FROM stock_reservations WHERE order_id='${L5_PAY_ORDER_ID}')" >/dev/null
  l5_pg inventory "DELETE FROM stock_reservations WHERE order_id='${L5_PAY_ORDER_ID}'" >/dev/null
  [ -n "$L5_PAYMENT_ID" ] && l5_pg payment "DELETE FROM outbox_event WHERE aggregate_id='${L5_PAYMENT_ID}'" >/dev/null
  [ -n "$L5_PAYMENT_ID" ] && l5_pg payment "DELETE FROM payments WHERE payment_id='${L5_PAYMENT_ID}'" >/dev/null
  l5_pg payment "DELETE FROM payment_callback_nonce WHERE channel='MOCK'" >/dev/null
  l5_pg order "DELETE FROM outbox_event WHERE aggregate_id='${L5_PAY_ORDER_ID}'" >/dev/null
  l5_pg order "DELETE FROM order_items WHERE order_id='${L5_PAY_ORDER_ID}'" >/dev/null
  l5_pg order "DELETE FROM orders WHERE order_id='${L5_PAY_ORDER_ID}'" >/dev/null
fi
[ "$L5_PAY_OK" = "1" ] && L5_PASSED+=("payment=发起支付+HMAC回调+扣减+订单PAID")

if [ ${#L5_PASSED[@]} -gt 0 ]; then
  echo "L5 业务可用        PASS   ${L5_PASSED[*]}"
  echo "  其余服务（notification/bff-web）仍为骨架，"
  echo "  对应用例 TC-10..TC-15 未启用，详见 make e2e 输出。"
else
  echo "L5 业务可用        FAIL"
fi
echo ""

if [ $fail -eq 0 ]; then
  echo "RESULT: PASS (L1/L2/L3/L5 verified, L4 skipped by design — see reasons above)"
  echo "报告: ${LOG}"
  exit 0
else
  echo "RESULT: FAIL"
  exit 30
fi
