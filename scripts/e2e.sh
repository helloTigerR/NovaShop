#!/usr/bin/env bash
# =============================================================================
# E2E 端到端用例（docs/08 §7，TC-01..TC-15）。
#
# 当前进度：
#   TC-01 用户登录   — 已实现（identity 垂直切片：JPA + BCrypt + RS256 JWT + Redis 令牌）
#   TC-02 商品详情   — 已实现（catalog 垂直切片：JPA + Redis 缓存 + Outbox 事件 + 乐观锁）
#   TC-03 商品搜索   — 已实现（OpenSearch + Kafka 事件同步 + 外部版本号幂等）
#   TC-04 购物车     — 已实现（Redis Hash/ZSet + TTL + JWT + 幂等）
#   TC-05 下单       — 已实现（catalog/inventory gRPC + JPA + Outbox + Kafka）
#   TC-06 下单幂等   — 已实现（唯一约束 + 请求哈希 + 原单恢复预占）
#   TC-07 库存不足   — 已实现（批量预占全回滚 + 订单 CLOSED + order.closed）
#   TC-08 支付回调   — 已实现（payment 垂直切片：gRPC + HMAC 验签 + 幂等 + 扣减）
#   TC-09 回调幂等   — 已实现（同报文重放不重复扣减/不重复发事件）
#   TC-10..TC-15     — NOT IMPLEMENTED，待对应服务垂直切片落地。
#
# 调用路径：宿主 → Nginx:80 → APISIX → 业务服务（真实用户路径，非直连容器）。
# 退出码：0 = 已实现用例全部通过；40 = 有用例失败（docs/08 §3.1）。
# =============================================================================
set -uo pipefail

MODE="${1:-compose}"
PROFILE="${2:-core}"
BASE="${E2E_BASE_URL:-http://127.0.0.1}/api/v1"
DC="docker compose --env-file deploy/compose/.env -f deploy/compose/docker-compose.yml --profile $PROFILE"
PG_USER="${PG_USER:-postgres}"
if [ -f deploy/compose/.env ]; then
  while IFS='=' read -r key value; do
    if [ "$key" = "PG_USER" ]; then PG_USER="$value"; fi
  done < deploy/compose/.env
fi

fail=0
pass=0

ok()   { echo "  [PASS] $1"; pass=$((pass + 1)); }
bad()  { echo "  [FAIL] $1"; fail=$((fail + 1)); }

# json_get <json> <python-expr-on-data>
json_get() { python3 -c "import sys,json; d=json.load(sys.stdin); print($2)" 2>/dev/null <<<"$1"; }

pg_query() {
  local database="$1" sql="$2"
  $DC exec -T postgres psql -U "$PG_USER" -d "$database" -Atc "$sql" 2>/dev/null
}

wait_order_outbox() {
  local order_id="$1" event_type="$2" status=""
  for ((i=0; i<40; i++)); do
    status=$(pg_query order "SELECT status FROM outbox_event WHERE aggregate_id='${order_id}' AND event_type='${event_type}' ORDER BY id DESC LIMIT 1")
    [ "$status" = "PUBLISHED" ] && return 0
    sleep 0.5
  done
  return 1
}

kafka_has_order() {
  local topic="$1" order_id="$2"
  $DC exec -T kafka kafka-console-consumer.sh --bootstrap-server kafka:9092 \
    --topic "$topic" --from-beginning --timeout-ms 10000 2>/dev/null \
    | python3 -c "import sys,json; oid='${order_id}'; print(any((lambda d: d.get('data',{}).get('orderId')==oid)(json.loads(line)) for line in sys.stdin if line.strip()))" 2>/dev/null
}

cleanup_order() {
  local order_id="$1"
  [ -n "$order_id" ] || return 0
  pg_query inventory "UPDATE stocks s SET available=s.available+i.quantity,reserved=s.reserved-i.quantity FROM stock_reservation_items i JOIN stock_reservations r ON r.reservation_id=i.reservation_id WHERE r.order_id='${order_id}' AND r.status='RESERVED' AND s.sku_id=i.sku_id" >/dev/null
  pg_query inventory "DELETE FROM stock_reservation_items WHERE reservation_id IN (SELECT reservation_id FROM stock_reservations WHERE order_id='${order_id}')" >/dev/null
  pg_query inventory "DELETE FROM stock_reservations WHERE order_id='${order_id}'" >/dev/null
  pg_query order "DELETE FROM outbox_event WHERE aggregate_id='${order_id}'" >/dev/null
  pg_query order "DELETE FROM order_items WHERE order_id='${order_id}'" >/dev/null
  pg_query order "DELETE FROM orders WHERE order_id='${order_id}'" >/dev/null
}

# ---- payment 垂直切片辅助 ----
PAYMENT_HMAC_SECRET="${PAYMENT_HMAC_SECRET:-dev-mock-secret}"
if [ -f deploy/compose/.env ]; then
  while IFS='=' read -r key value; do
    [ "$key" = "PAYMENT_HMAC_SECRET" ] && PAYMENT_HMAC_SECRET="$value"
  done < deploy/compose/.env
fi
# 与 payment 服务约定一致：signingString = timestamp|nonce|rawBody，小写 hex HMAC-SHA256
sign_callback() {
  local ts="$1" nonce="$2" body="$3"
  printf '%s' "${ts}|${nonce}|${body}" | openssl dgst -sha256 -hmac "$PAYMENT_HMAC_SECRET" 2>/dev/null | awk '{print $NF}'
}
wait_payment_outbox() {
  local pid="$1"
  for ((i=0; i<40; i++)); do
    [ "$(pg_query payment "SELECT status FROM outbox_event WHERE aggregate_id='${pid}' AND event_type='novashop.payment.payment.succeeded.v1' ORDER BY id DESC LIMIT 1")" = "PUBLISHED" ] && return 0
    sleep 0.5
  done
  return 1
}
wait_order_status() {
  local order_id="$1" want="$2"
  for ((i=0; i<40; i++)); do
    [ "$(pg_query order "SELECT status FROM orders WHERE order_id='${order_id}'")" = "$want" ] && return 0
    sleep 0.5
  done
  return 1
}
kafka_count_order() {
  local topic="$1" oid="$2"
  $DC exec -T kafka kafka-console-consumer.sh --bootstrap-server kafka:9092 \
    --topic "$topic" --from-beginning --timeout-ms 10000 2>/dev/null \
    | python3 -c "import sys,json; oid='${oid}'; print(sum(1 for line in sys.stdin if line.strip() and json.loads(line).get('data',{}).get('orderId')==oid))" 2>/dev/null
}
# 清理已支付订单：扣减后 reserved=0，仅回补 available；删除 payment/order/outbox/nonce/预占
cleanup_paid_order() {
  local order_id="$1"
  [ -n "$order_id" ] || return 0
  local pid
  pid=$(pg_query order "SELECT payment_id FROM orders WHERE order_id='${order_id}'")
  pg_query inventory "UPDATE stocks s SET available=s.available+i.quantity FROM stock_reservation_items i JOIN stock_reservations r ON r.reservation_id=i.reservation_id WHERE r.order_id='${order_id}' AND s.sku_id=i.sku_id" >/dev/null
  pg_query inventory "DELETE FROM stock_reservation_items WHERE reservation_id IN (SELECT reservation_id FROM stock_reservations WHERE order_id='${order_id}')" >/dev/null
  pg_query inventory "DELETE FROM stock_reservations WHERE order_id='${order_id}'" >/dev/null
  if [ -n "$pid" ]; then
    pg_query payment "DELETE FROM outbox_event WHERE aggregate_id='${pid}'" >/dev/null
    pg_query payment "DELETE FROM payments WHERE payment_id='${pid}'" >/dev/null
  fi
  pg_query payment "DELETE FROM payment_callback_nonce WHERE channel='MOCK'" >/dev/null
  pg_query order "DELETE FROM outbox_event WHERE aggregate_id='${order_id}'" >/dev/null
  pg_query order "DELETE FROM order_items WHERE order_id='${order_id}'" >/dev/null
  pg_query order "DELETE FROM orders WHERE order_id='${order_id}'" >/dev/null
}

# 等待最终一致的检索结果；额外参数原样传给 curl（如 --data-urlencode）。
wait_search() {
  local keyword="$1" expression="$2"
  shift 2
  WAIT_BODY=""
  for ((i=0; i<40; i++)); do
    WAIT_BODY=$(curl -s --max-time 10 -G "$BASE/search" \
      --data-urlencode "q=$keyword" "$@")
    if [ "$(json_get "$WAIT_BODY" "$expression")" = "True" ]; then
      return 0
    fi
    sleep 0.5
  done
  return 1
}

echo "NovaShop E2E  base=${BASE}"
echo "==================================================================="
echo "TC-01 用户登录（identity 垂直切片）"
echo "-------------------------------------------------------------------"

# --- 1. 种子用户登录 ---
LOGIN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d '{"principal":"zhangsan","password":"P@ssw0rd123"}')
AT=$(json_get "$LOGIN" "d['data']['accessToken']")
RT=$(json_get "$LOGIN" "d['data']['refreshToken']")
EXPIRES=$(json_get "$LOGIN" "d['data']['expiresIn']")

if [ -n "$AT" ] && [ -n "$RT" ]; then ok "登录返回访问/刷新令牌"; else bad "登录未返回令牌：$LOGIN"; fi
[ "$(awk -F. '{print NF}' <<<"$AT")" = "3" ] && ok "访问令牌为三段式 JWT" || bad "访问令牌非 JWT 格式"
# RS256 → header {"alg":"RS256"}
HEADER=$(cut -d. -f1 <<<"$AT")
ALG=$(python3 -c "import sys,base64,json;s='$HEADER';s+='='*(-len(s)%4);print(json.loads(base64.urlsafe_b64decode(s))['alg'])" 2>/dev/null)
[ "$ALG" = "RS256" ] && ok "签名算法 RS256" || bad "签名算法异常：$ALG"
[ "$EXPIRES" = "900" ] && ok "expiresIn=900（15 分钟）" || bad "expiresIn 异常：$EXPIRES"

# --- 2. 携带令牌访问当前用户 ---
ME=$(curl -s "$BASE/users/me" -H "Authorization: Bearer $AT")
PHONE=$(json_get "$ME" "d['data']['phone']")
[ "$(json_get "$ME" "d['data']['username']")" = "zhangsan" ] && ok "GET /users/me 返回当前用户" || bad "users/me 异常：$ME"
[ "$PHONE" = "138****8000" ] && ok "手机号脱敏 $PHONE" || bad "手机号未脱敏：$PHONE"

# --- 3. 刷新令牌轮换 ---
R1=$(curl -s -X POST "$BASE/auth/refresh" -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$RT\"}")
NEWRT=$(json_get "$R1" "d['data']['refreshToken']")
NEWAT=$(json_get "$R1" "d['data']['accessToken']")
{ [ -n "$NEWRT" ] && [ "$NEWRT" != "$RT" ]; } && ok "刷新令牌已轮换" || bad "刷新令牌未轮换"

# --- 4. 重放旧刷新令牌必须失败（IDN-2001）---
REPLAY=$(curl -s -X POST "$BASE/auth/refresh" -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$RT\"}")
[ "$(json_get "$REPLAY" "d['code']")" = "IDN-2001" ] && ok "旧刷新令牌重放被拒（IDN-2001）" || bad "重放未被拒绝：$REPLAY"

# --- 5. 错误密码（IDN-2003），且与账号不存在同码 ---
WRONG=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d '{"principal":"zhangsan","password":"wrong-pass-1"}')
[ "$(json_get "$WRONG" "d['code']")" = "IDN-2003" ] && ok "错误密码返回 IDN-2003" || bad "错误密码处理异常：$WRONG"
GHOST=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d '{"principal":"no_such_user","password":"wrong-pass-1"}')
[ "$(json_get "$GHOST" "d['code']")" = "IDN-2003" ] && ok "账号不存在同码（防枚举）" || bad "账号枚举风险：$GHOST"

# --- 6. 注册新用户（用户名带时间戳，保证用例可重复执行）---
SUFFIX=$(date +%s)
NEWUSER="e2e_${SUFFIX}"
NEWPHONE="139${SUFFIX: -8}"
REG=$(curl -s -X POST "$BASE/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$NEWUSER\",\"phone\":\"$NEWPHONE\",\"password\":\"Test123456\",\"nickname\":\"E2E\"}")
[ -n "$(json_get "$REG" "d['data']['accessToken']")" ] && ok "注册成功并直接签发令牌" || bad "注册失败：$REG"

# --- 7. 重复注册必须 409（IDN-2002）---
DUP=$(curl -s -X POST "$BASE/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$NEWUSER\",\"phone\":\"$NEWPHONE\",\"password\":\"Test123456\"}")
[ "$(json_get "$DUP" "d['code']")" = "IDN-2002" ] && ok "重复注册返回 IDN-2002（唯一约束）" || bad "重复注册未被拒绝：$DUP"

# --- 8. 登出 ---
LOGOUT_CODE=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE/auth/logout" -H "Authorization: Bearer $AT")
[ "$LOGOUT_CODE" = "204" ] && ok "登出返回 204" || bad "登出异常：HTTP $LOGOUT_CODE"

# --- 9. 吊销后的旧访问令牌必须失效 ---
REVOKED=$(curl -s "$BASE/users/me" -H "Authorization: Bearer $AT")
[ "$(json_get "$REVOKED" "d['code']")" = "IDN-2001" ] && ok "吊销后旧令牌被拒（IDN-2001）" || bad "吊销未生效：$REVOKED"

# --- 10. 新令牌仍可用；无令牌必须 401 ---
BYID=$(curl -s "$BASE/users/1839201938472910001" -H "Authorization: Bearer $NEWAT")
[ "$(json_get "$BYID" "d['data']['userId']")" = "1839201938472910001" ] && ok "按 ID 查询用户" || bad "按 ID 查询异常：$BYID"
NOAUTH=$(curl -s -o /dev/null -w "%{http_code}" "$BASE/users/me")
if [ "$NOAUTH" = "401" ] || [ "$NOAUTH" = "403" ]; then
  ok "无令牌访问被拒（HTTP ${NOAUTH}）"
else
  bad "无令牌未被拦截：HTTP ${NOAUTH}"
fi

echo ""
echo "TC-01 结果：PASS=$pass  FAIL=$fail"

echo "==================================================================="
echo "TC-02 商品详情（catalog 垂直切片）"
echo "-------------------------------------------------------------------"

# --- 1. 详情：价格与库存字段完整 ---
P1_HEADERS=$(curl -s -D- -o /tmp/e2e-p1.json "$BASE/products/10001")
P1=$(cat /tmp/e2e-p1.json)
[ "$(json_get "$P1" "d['data']['title']")" = "无线降噪耳机" ] && ok "详情返回正确商品" || bad "详情异常：$P1"
[ "$(json_get "$P1" "d['data']['minPriceAmount']")" = "9950" ] && ok "minPriceAmount=9950（取最低 SKU 价）" || bad "最低价异常"
[ "$(json_get "$P1" "len(d['data']['skus'])")" = "2" ] && ok "含 2 个 SKU" || bad "SKU 数量异常"

# --- 2. 二次请求命中缓存 ---
P1_CACHE=$(grep -i '^X-Cache:' <<<"$P1_HEADERS" | tr -d '\r' | awk '{print $2}')
P2_HEADERS=$(curl -s -D- -o /dev/null "$BASE/products/10001")
P2_CACHE=$(grep -i '^X-Cache:' <<<"$P2_HEADERS" | tr -d '\r' | awk '{print $2}')
[ "$P2_CACHE" = "HIT" ] && ok "二次请求命中缓存（X-Cache: ${P1_CACHE}→${P2_CACHE}）" || bad "缓存未命中：${P1_CACHE}→${P2_CACHE}"

# --- 3. 列表分页 ---
LIST=$(curl -s "$BASE/products?page=1&size=1")
[ "$(json_get "$LIST" "d['size']")" = "1" ] && ok "分页 size 生效" || bad "分页异常：$LIST"
LIST_TOTAL=$(json_get "$LIST" "d['total']")
if [ -n "$LIST_TOTAL" ] && [ "$LIST_TOTAL" -ge 2 ]; then
  ok "列表返回种子商品（total=${LIST_TOTAL}）"
else
  bad "列表为空"
fi
[ "$(json_get "$LIST" "d['totalPages'] >= 2")" = "True" ] && ok "totalPages 计算正确" || bad "totalPages 异常"

# --- 4. 过滤：类目与关键词 ---
BYCAT=$(curl -s "$BASE/products?categoryId=20002")
[ "$(json_get "$BYCAT" "all(i['categoryId']=='20002' for i in d['data'])")" = "True" ] && ok "类目过滤生效" || bad "类目过滤异常"
BYKW=$(curl -s "$BASE/products?keyword=%E8%80%B3%E6%9C%BA")
[ "$(json_get "$BYKW" "len(d['data']) >= 1")" = "True" ] && ok "标题关键词过滤生效" || bad "关键词过滤异常"

# --- 5. 404 分支 ---
NOTFOUND=$(curl -s "$BASE/products/99999999")
[ "$(json_get "$NOTFOUND" "d['code']")" = "CAT-3001" ] && ok "不存在商品返回 CAT-3001" || bad "404 分支异常：$NOTFOUND"

# --- 6. 类目树 ---
TREE=$(curl -s "$BASE/categories")
[ "$(json_get "$TREE" "len(d['data'][0]['children'])")" = "2" ] && ok "类目树正确组装父子层级" || bad "类目树异常：$TREE"

# --- 7. 写链路：创建 → 乐观锁更新 → 版本冲突 → 删除 ---
NEWPROD=$(curl -s -X POST "$BASE/products" -H 'Content-Type: application/json' \
  -d "{\"title\":\"E2E测试商品${SUFFIX}\",\"categoryId\":\"20002\",\"skus\":[{\"attributes\":{\"color\":\"黑\"},\"priceAmount\":19900}]}")
NPID=$(json_get "$NEWPROD" "d['data']['productId']")
[ -n "$NPID" ] && ok "创建商品成功（ON_SALE）" || bad "创建商品失败：$NEWPROD"

UPD=$(curl -s -X PUT "$BASE/products/$NPID" -H 'Content-Type: application/json' \
  -d '{"title":"E2E更新","categoryId":"20002","version":1,"skus":[{"attributes":{},"priceAmount":17900}]}')
[ "$(json_get "$UPD" "d['data']['version']")" = "2" ] && ok "乐观锁更新成功（version 1→2）" || bad "更新失败：$UPD"

CONFLICT=$(curl -s -X PUT "$BASE/products/$NPID" -H 'Content-Type: application/json' \
  -d '{"title":"冲突","categoryId":"20002","version":1,"skus":[{"attributes":{},"priceAmount":100}]}')
[ "$(json_get "$CONFLICT" "d['code']")" = "COM-1004" ] && ok "过期版本被拒（COM-1004 乐观锁）" || bad "乐观锁未生效：$CONFLICT"

DELCODE=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE/products/$NPID")
[ "$DELCODE" = "204" ] && ok "删除返回 204" || bad "删除异常：HTTP $DELCODE"
AFTERDEL=$(curl -s "$BASE/products/$NPID")
[ "$(json_get "$AFTERDEL" "d['code']")" = "CAT-3001" ] && ok "软删后详情不可见" || bad "软删未生效：$AFTERDEL"

echo ""
echo "TC-02 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01）"

echo "==================================================================="
echo "TC-03 商品搜索（search 垂直切片）"
echo "-------------------------------------------------------------------"

# --- 1. 种子索引：相关度命中、非降级、标题高亮 ---
SEED_SEARCH=$(curl -s -G "$BASE/search" --data-urlencode "q=耳机")
[ "$(json_get "$SEED_SEARCH" "any(i['productId']=='10001' for i in d['data'])")" = "True" ] \
  && ok "种子商品经 catalog 事件同步并可检索" || bad "种子商品检索异常：$SEED_SEARCH"
[ "$(json_get "$SEED_SEARCH" "d['degraded'] is False")" = "True" ] \
  && ok "OpenSearch 正常返回（degraded=false）" || bad "检索意外降级：$SEED_SEARCH"
[ "$(json_get "$SEED_SEARCH" "bool(d['data'] and d['data'][0].get('highlight',{}).get('title'))")" = "True" ] \
  && ok "标题关键词高亮返回" || bad "高亮缺失：$SEED_SEARCH"

SEED_FILTER=$(curl -s -G "$BASE/search" --data-urlencode "q=耳机" \
  --data-urlencode "categoryId=20002" --data-urlencode "minPrice=9000" --data-urlencode "maxPrice=10000")
[ "$(json_get "$SEED_FILTER" "d['total'] >= 1 and all(i['categoryId']=='20002' and 9000 <= i['priceAmount'] <= 10000 for i in d['data'])")" = "True" ] \
  && ok "类目与价格过滤生效" || bad "过滤条件异常：$SEED_FILTER"

# --- 2. 独立临时商品：避免历史数据影响排序与分页断言 ---
SEARCH_KEYWORD="检索${SUFFIX}"
SEARCH_OLD_TITLE="${SEARCH_KEYWORD}旧标题"
SEARCH_NEW_TITLE="${SEARCH_KEYWORD}甲"
SEARCH_OTHER_TITLE="${SEARCH_KEYWORD}乙"
SPA=$(curl -s -X POST "$BASE/products" -H 'Content-Type: application/json' \
  -d "{\"title\":\"${SEARCH_OLD_TITLE}\",\"categoryId\":\"20002\",\"skus\":[{\"attributes\":{},\"priceAmount\":20000}]}")
SPB=$(curl -s -X POST "$BASE/products" -H 'Content-Type: application/json' \
  -d "{\"title\":\"${SEARCH_OTHER_TITLE}\",\"categoryId\":\"20002\",\"skus\":[{\"attributes\":{},\"priceAmount\":10000}]}")
SPIDA=$(json_get "$SPA" "d['data']['productId']")
SPIDB=$(json_get "$SPB" "d['data']['productId']")
[ -n "$SPIDA" ] && ok "检索临时商品 A 创建成功" || bad "临时商品 A 创建失败：$SPA"
[ -n "$SPIDB" ] && ok "检索临时商品 B 创建成功" || bad "临时商品 B 创建失败：$SPB"

if [ -z "$SPIDA" ] || [ -z "$SPIDB" ]; then
  bad "临时商品未就绪，后续搜索链路未执行"
else
  if wait_search "$SEARCH_KEYWORD" "d['total'] == 2 and not d['degraded']"; then
    ok "CREATE 事件已同步两个商品到 OpenSearch"
  else
    bad "CREATE 事件同步超时：$WAIT_BODY"
  fi

  # --- 3. 价格排序、分页与 searchAfter ---
  PAGE1=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_KEYWORD" \
    --data-urlencode "sort=price_asc" --data-urlencode "from=0" --data-urlencode "size=1")
  [ "$(json_get "$PAGE1" "d['data'][0]['productId']")" = "$SPIDB" ] \
    && ok "price_asc 首先返回低价商品" || bad "价格升序异常：$PAGE1"
  [ "$(json_get "$PAGE1" "d['total']==2 and d['totalPages']==2 and d['from']==0 and d['size']==1")" = "True" ] \
    && ok "from/size/totalPages 分页计算正确" || bad "分页元数据异常：$PAGE1"
  CURSOR=$(json_get "$PAGE1" "d['searchAfter']")
  PAGE2=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_KEYWORD" \
    --data-urlencode "sort=price_asc" --data-urlencode "size=1" --data-urlencode "searchAfter=$CURSOR")
  [ "$(json_get "$PAGE2" "d['data'][0]['productId']")" = "$SPIDA" ] \
    && ok "searchAfter 返回下一页且不重复" || bad "searchAfter 异常：$PAGE2"
  PRICE_DESC=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_KEYWORD" \
    --data-urlencode "sort=price_desc" --data-urlencode "size=2")
  [ "$(json_get "$PRICE_DESC" "d['data'][0]['productId']")" = "$SPIDA" ] \
    && ok "price_desc 首先返回高价商品" || bad "价格降序异常：$PRICE_DESC"
  OTHER_CATEGORY=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_KEYWORD" \
    --data-urlencode "categoryId=20003")
  [ "$(json_get "$OTHER_CATEGORY" "d['total']==0")" = "True" ] \
    && ok "临时商品类目过滤正确排除" || bad "类目过滤异常：$OTHER_CATEGORY"
  PRICE_FILTER=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_KEYWORD" \
    --data-urlencode "minPrice=15000" --data-urlencode "maxPrice=25000")
  [ "$(json_get "$PRICE_FILTER" "d['total']==1 and d['data'][0]['productId']=='$SPIDA'")" = "True" ] \
    && ok "临时商品价格区间过滤正确" || bad "价格过滤异常：$PRICE_FILTER"

  # --- 4. UPDATE 事件与旧版本 Kafka 重投幂等 ---
  SEARCH_UPDATE=$(curl -s -X PUT "$BASE/products/$SPIDA" -H 'Content-Type: application/json' \
    -d "{\"title\":\"${SEARCH_NEW_TITLE}\",\"categoryId\":\"20002\",\"version\":1,\"skus\":[{\"attributes\":{},\"priceAmount\":30000}]}")
  [ "$(json_get "$SEARCH_UPDATE" "d['data']['version']")" = "2" ] \
    && ok "检索临时商品更新至 version=2" || bad "临时商品更新失败：$SEARCH_UPDATE"
  if wait_search "$SEARCH_NEW_TITLE" "d['total']==1 and d['data'][0]['productId']=='$SPIDA' and d['data'][0]['priceAmount']==30000"; then
    ok "UPDATE 事件同步新标题与价格"
  else
    bad "UPDATE 事件同步超时：$WAIT_BODY"
  fi
  OLD_AFTER_UPDATE=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_OLD_TITLE")
  [ "$(json_get "$OLD_AFTER_UPDATE" "d['total']==0")" = "True" ] \
    && ok "更新后旧标题不再命中" || bad "旧标题仍可命中：$OLD_AFTER_UPDATE"

  STALE=$(python3 -c 'import json,sys; print(json.dumps({"id":"e2e-stale-"+sys.argv[3],"data":{"productId":sys.argv[1],"changeType":"CREATED","title":sys.argv[2],"categoryId":"20002","minPriceAmount":20000,"salesCount":0,"status":"ON_SALE","version":1}},ensure_ascii=False))' \
    "$SPIDA" "$SEARCH_OLD_TITLE" "$SUFFIX")
  if printf '%s|%s\n' "$SPIDA" "$STALE" | $DC exec -T kafka kafka-console-producer.sh \
      --bootstrap-server localhost:9092 --topic novashop.catalog.product.changed.v1 \
      --property parse.key=true --property key.separator='|' >/dev/null 2>&1; then
    STALE_REJECTED=0
    for ((i=0; i<40; i++)); do
      if $DC logs --since 10m search 2>/dev/null \
          | grep -Fq "skip stale document: productId=${SPIDA} version=1"; then
        STALE_REJECTED=1
        break
      fi
      sleep 0.5
    done
    if [ "$STALE_REJECTED" -eq 1 ]; then
      RAW_DOC=$($DC exec -T opensearch curl -fsS \
        "http://localhost:9200/novashop-products/_doc/$SPIDA" 2>/dev/null)
      if [ "$(json_get "$RAW_DOC" "d['_version']==2 and d['_source']['title']=='$SEARCH_NEW_TITLE' and d['_source']['priceAmount']==30000")" = "True" ]; then
        ok "旧版本 Kafka 重投被外部版本号幂等拒绝"
      else
        bad "旧版本事件覆盖了新文档：$RAW_DOC"
      fi
    else
      bad "未观察到旧版本事件幂等拒绝日志"
    fi
  else
    bad "旧版本 Kafka 事件投递失败"
  fi

  NEWEST=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_KEYWORD" \
    --data-urlencode "sort=newest" --data-urlencode "size=2")
  [ "$(json_get "$NEWEST" "d['data'][0]['productId']")" = "$SPIDA" ] \
    && ok "newest 首先返回最近更新商品" || bad "上新排序异常：$NEWEST"
  SALES=$(curl -s -G "$BASE/search" --data-urlencode "q=$SEARCH_KEYWORD" \
    --data-urlencode "sort=sales_desc" --data-urlencode "size=2")
  [ "$(json_get "$SALES" "len(d['data'])==2 and [i['productId'] for i in d['data']]==sorted([i['productId'] for i in d['data']],reverse=True)")" = "True" ] \
    && ok "sales_desc 同销量时按 productId 稳定排序" || bad "销量排序异常：$SALES"

  # --- 5. DELETE 事件清理索引 ---
  DEL_SEARCH_A=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE/products/$SPIDA")
  DEL_SEARCH_B=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE/products/$SPIDB")
  if [ "$DEL_SEARCH_A" = "204" ] && [ "$DEL_SEARCH_B" = "204" ]; then
    ok "临时商品删除请求成功"
  else
    bad "临时商品删除异常：A=${DEL_SEARCH_A} B=${DEL_SEARCH_B}"
  fi
  if wait_search "$SEARCH_KEYWORD" "d['total'] == 0"; then
    ok "DELETE 事件已移除两个检索文档"
  else
    bad "DELETE 事件同步超时：$WAIT_BODY"
  fi
fi

# --- 6. 参数边界 ---
MISSING_Q=$(curl -s "$BASE/search")
[ "$(json_get "$MISSING_Q" "d['code']")" = "COM-1001" ] \
  && ok "缺少 q 返回 COM-1001" || bad "缺少 q 处理异常：$MISSING_Q"
SEARCH_BLANK=$(curl -s -G "$BASE/search" --data-urlencode "q= ")
[ "$(json_get "$SEARCH_BLANK" "d['code']")" = "COM-1001" ] \
  && ok "空白 q 返回 COM-1001" || bad "空白 q 处理异常：$SEARCH_BLANK"
DEEP_WINDOW=$(curl -s -G "$BASE/search" --data-urlencode "q=耳机" \
  --data-urlencode "from=9999" --data-urlencode "size=2")
[ "$(json_get "$DEEP_WINDOW" "d['code']")" = "COM-1001" ] \
  && ok "from+size>10000 被拒绝并提示 searchAfter" || bad "深分页边界异常：$DEEP_WINDOW"

echo ""
echo "TC-03 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01/TC-02）"

echo "==================================================================="
echo "TC-04 购物车（cart 垂直切片）"
echo "-------------------------------------------------------------------"

# 使用 TC-01 独立注册用户，避免读取或清理种子用户的既有购物车。
CART_AT=$(json_get "$REG" "d['data']['accessToken']")
CART_ME=$(curl -s "$BASE/users/me" -H "Authorization: Bearer $CART_AT")
CART_USER=$(json_get "$CART_ME" "d['data']['userId']")
CART_KEY="cart-e2e-${SUFFIX}-0000000001"
CART_KEY_B="${CART_KEY}B"
[ -n "$CART_AT" ] && [ -n "$CART_USER" ] && ok "独立购物车用户与 JWT 已就绪" || bad "缺少购物车测试身份"

# --- 1. 无令牌与伪造身份头均被拒绝；服务端只信任 JWT sub ---
CART_NOAUTH=$(curl -s "$BASE/cart/items")
[ "$(json_get "$CART_NOAUTH" "d['code']")" = "IDN-2001" ] \
  && ok "无令牌访问购物车返回 IDN-2001" || bad "无令牌处理异常：$CART_NOAUTH"
CART_FORGED_CODE=$(curl -s -o /dev/null -w "%{http_code}" "$BASE/cart/items" -H 'X-User-Id: forged-user')
[ "$CART_FORGED_CODE" = "401" ] && ok "伪造 X-User-Id 不能绕过鉴权" || bad "伪造身份头未被拒绝：HTTP $CART_FORGED_CODE"
CART_MISSING_IDEM=$(curl -s -X PUT "$BASE/cart/items" -H "Authorization: Bearer $CART_AT" \
  -H 'Content-Type: application/json' -d '{"skuId":"10001-1","quantity":2}')
[ "$(json_get "$CART_MISSING_IDEM" "d['code']")" = "COM-1001" ] \
  && ok "PUT 缺少 Idempotency-Key 返回 COM-1001" || bad "幂等键必填校验异常：$CART_MISSING_IDEM"

# --- 2. 加购、首次结果重放与异请求冲突 ---
CART_ADD=$(curl -s -X PUT "$BASE/cart/items" -H "Authorization: Bearer $CART_AT" \
  -H 'X-User-Id: forged-user' -H "Idempotency-Key: $CART_KEY" -H 'Content-Type: application/json' \
  -d '{"skuId":"10001-1","quantity":2}')
[ "$(json_get "$CART_ADD" "d['data']['items'][0]['quantity']")" = "2" ] \
  && ok "首次加购数量正确且忽略伪造身份头" || bad "首次加购异常：$CART_ADD"
CART_ADDED_AT=$(json_get "$CART_ADD" "d['data']['items'][0]['addedAt']")
CART_REPLAY=$(curl -s -X PUT "$BASE/cart/items" -H "Authorization: Bearer $CART_AT" \
  -H "Idempotency-Key: $CART_KEY" -H 'Content-Type: application/json' \
  -d '{"skuId":"10001-1","quantity":2}')
[ "$(json_get "$CART_REPLAY" "d['data']['items'][0]['quantity']")" = "2" ] \
  && [ "$(json_get "$CART_REPLAY" "d['data']['items'][0]['addedAt']")" = "$CART_ADDED_AT" ] \
  && ok "同键同请求返回首次 CartView，不重复累加" || bad "幂等重放异常：$CART_REPLAY"
CART_CONFLICT=$(curl -s -X PUT "$BASE/cart/items" -H "Authorization: Bearer $CART_AT" \
  -H "Idempotency-Key: $CART_KEY" -H 'Content-Type: application/json' \
  -d '{"skuId":"10001-1","quantity":3}')
[ "$(json_get "$CART_CONFLICT" "d['code']")" = "COM-1001" ] \
  && ok "同键异请求返回 COM-1001" || bad "幂等冲突处理异常：$CART_CONFLICT"
CART_AFTER_CONFLICT=$(curl -s "$BASE/cart/items" -H "Authorization: Bearer $CART_AT")
[ "$(json_get "$CART_AFTER_CONFLICT" "d['data']['items'][0]['quantity']")" = "2" ] \
  && ok "幂等冲突未修改购物车数量" || bad "冲突请求产生副作用：$CART_AFTER_CONFLICT"

CART_ADD_B=$(curl -s -X PUT "$BASE/cart/items" -H "Authorization: Bearer $CART_AT" \
  -H "Idempotency-Key: $CART_KEY_B" -H 'Content-Type: application/json' \
  -d '{"skuId":"10002-1","quantity":1,"selected":false}')
[ "$(json_get "$CART_ADD_B" "len(d['data']['items'])")" = "2" ] \
  && [ "$(json_get "$CART_ADD_B" "d['data']['totalSelectedCount']")" = "2" ] \
  && ok "新 SKU 加购与未选中汇总正确" || bad "第二条目加购异常：$CART_ADD_B"

# --- 3. 直接检查 Redis Hash JSON 与两个业务键 TTL ---
CART_HASH=$($DC exec -T redis redis-cli --raw HGET "ns:dev:cart:items:$CART_USER" "10001-1" 2>/dev/null)
[ "$(json_get "$CART_HASH" "d['qty']")" = "2" ] \
  && [ "$(json_get "$CART_HASH" "d['selected']")" = "True" ] \
  && [ -n "$(json_get "$CART_HASH" "d['addedAt']")" ] \
  && ok "Redis Hash 保存 qty/selected/addedAt JSON" || bad "Redis Hash 数据异常：$CART_HASH"
CART_ITEMS_TTL=$($DC exec -T redis redis-cli --raw TTL "ns:dev:cart:items:$CART_USER" 2>/dev/null)
CART_RECENT_TTL=$($DC exec -T redis redis-cli --raw TTL "ns:dev:cart:recent:$CART_USER" 2>/dev/null)
if [[ "$CART_ITEMS_TTL" =~ ^[0-9]+$ ]] && [[ "$CART_RECENT_TTL" =~ ^[0-9]+$ ]] \
    && [ "$CART_ITEMS_TTL" -gt 0 ] && [ "$CART_ITEMS_TTL" -le 2592000 ] \
    && [ "$CART_RECENT_TTL" -gt 0 ] && [ "$CART_RECENT_TTL" -le 2592000 ]; then
  ok "items/recent 均设置 30 天 TTL（${CART_ITEMS_TTL}/${CART_RECENT_TTL} 秒）"
else
  bad "Redis TTL 异常：items=${CART_ITEMS_TTL} recent=${CART_RECENT_TTL}"
fi

# --- 4. PATCH、空 PATCH、批量选择与参数错误 ---
CART_PATCH=$(curl -s -X PATCH "$BASE/cart/items/10002-1" -H "Authorization: Bearer $CART_AT" \
  -H 'Content-Type: application/json' -d '{"quantity":3,"selected":true}')
[ "$(json_get "$CART_PATCH" "d['data']['totalSelectedCount']")" = "5" ] \
  && ok "PATCH 同时更新数量与选中状态" || bad "PATCH 异常：$CART_PATCH"
CART_EMPTY_PATCH=$(curl -s -X PATCH "$BASE/cart/items/10002-1" -H "Authorization: Bearer $CART_AT" \
  -H 'Content-Type: application/json' -d '{}')
[ "$(json_get "$CART_EMPTY_PATCH" "d['data']['totalSelectedCount']")" = "5" ] \
  && ok "空 PATCH 无副作用成功" || bad "空 PATCH 异常：$CART_EMPTY_PATCH"
CART_PATCH_404=$(curl -s -X PATCH "$BASE/cart/items/not-exists" -H "Authorization: Bearer $CART_AT" \
  -H 'Content-Type: application/json' -d '{"quantity":1}')
[ "$(json_get "$CART_PATCH_404" "d['code']")" = "CRT-7002" ] \
  && ok "PATCH 不存在条目返回 CRT-7002" || bad "条目不存在处理异常：$CART_PATCH_404"
CART_PATCH_400=$(curl -s -X PATCH "$BASE/cart/items/10002-1" -H "Authorization: Bearer $CART_AT" \
  -H 'Content-Type: application/json' -d '{"quantity":1000}')
[ "$(json_get "$CART_PATCH_400" "d['code']")" = "COM-1001" ] \
  && ok "数量超过 999 返回 COM-1001" || bad "数量边界处理异常：$CART_PATCH_400"

CART_SELECT_ONE=$(curl -s -X POST "$BASE/cart/items/select" -H "Authorization: Bearer $CART_AT" \
  -H 'Content-Type: application/json' -d '{"skuIds":["10001-1","10001-1","missing"],"selected":false}')
[ "$(json_get "$CART_SELECT_ONE" "d['data']['totalSelectedCount']")" = "3" ] \
  && ok "批量选择去重并忽略不存在 SKU" || bad "指定 SKU 批选异常：$CART_SELECT_ONE"
CART_SELECT_ALL=$(curl -s -X POST "$BASE/cart/items/select" -H "Authorization: Bearer $CART_AT" \
  -H 'Content-Type: application/json' -d '{"skuIds":[],"selected":true}')
[ "$(json_get "$CART_SELECT_ALL" "d['data']['totalSelectedCount']")" = "5" ] \
  && ok "空 skuIds 表示全部选中" || bad "全选处理异常：$CART_SELECT_ALL"

# --- 5. 单删/清空幂等，空车删除业务键，旧吊销令牌同样拒绝 ---
CART_DEL_CODE=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE/cart/items/10002-1" \
  -H "Authorization: Bearer $CART_AT")
CART_DEL_AGAIN=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE/cart/items/10002-1" \
  -H "Authorization: Bearer $CART_AT")
[ "$CART_DEL_CODE" = "204" ] && [ "$CART_DEL_AGAIN" = "204" ] \
  && ok "单条目删除幂等并返回 204" || bad "单删异常：${CART_DEL_CODE}/${CART_DEL_AGAIN}"
CART_AFTER_DEL=$(curl -s "$BASE/cart/items" -H "Authorization: Bearer $CART_AT")
[ "$(json_get "$CART_AFTER_DEL" "len(d['data']['items'])")" = "1" ] \
  && [ "$(json_get "$CART_AFTER_DEL" "d['data']['totalSelectedCount']")" = "2" ] \
  && ok "单删后剩余条目与汇总正确" || bad "单删后状态异常：$CART_AFTER_DEL"
CART_CLEAR_CODE=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE/cart/items" \
  -H "Authorization: Bearer $CART_AT")
CART_CLEAR_AGAIN=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE "$BASE/cart/items" \
  -H "Authorization: Bearer $CART_AT")
[ "$CART_CLEAR_CODE" = "204" ] && [ "$CART_CLEAR_AGAIN" = "204" ] \
  && ok "清空购物车幂等并返回 204" || bad "清空异常：${CART_CLEAR_CODE}/${CART_CLEAR_AGAIN}"
CART_EMPTY=$(curl -s "$BASE/cart/items" -H "Authorization: Bearer $CART_AT")
[ "$(json_get "$CART_EMPTY" "len(d['data']['items'])")" = "0" ] \
  && [ "$(json_get "$CART_EMPTY" "d['data']['totalSelectedCount']")" = "0" ] \
  && ok "清空后返回真正空车" || bad "空车视图异常：$CART_EMPTY"
CART_KEYS_LEFT=$($DC exec -T redis redis-cli --raw EXISTS "ns:dev:cart:items:$CART_USER" "ns:dev:cart:recent:$CART_USER" 2>/dev/null)
[ "$CART_KEYS_LEFT" = "0" ] && ok "空车删除 items/recent 两个 Redis 键" || bad "空车键未清理：$CART_KEYS_LEFT"
CART_REVOKED=$(curl -s "$BASE/cart/items" -H "Authorization: Bearer $AT")
[ "$(json_get "$CART_REVOKED" "d['code']")" = "IDN-2001" ] \
  && ok "identity 已吊销令牌访问 cart 被拒" || bad "cart 吊销检查异常：$CART_REVOKED"

echo ""
echo "TC-04 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01～TC-03）"

echo "==================================================================="
echo "TC-05 下单（catalog + inventory + order 垂直切片）"
echo "-------------------------------------------------------------------"

ORDER_AT="$CART_AT"
ORDER_USER="$CART_USER"
ORDER_KEY="order-e2e-${SUFFIX}-000000000001"
ORDER_BODY='{"items":[{"skuId":"10001-1","quantity":2}],"addressId":"90001","couponId":null,"remark":"E2E checkout"}'
ORDER_STOCK_BEFORE=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
ORDER_RESERVED_BEFORE=$(pg_query inventory "SELECT reserved FROM stocks WHERE sku_id='10001-1'")

ORDER_NOAUTH=$(curl -s -X POST "$BASE/orders" -H "Idempotency-Key: $ORDER_KEY" \
  -H 'Content-Type: application/json' -d "$ORDER_BODY")
[ "$(json_get "$ORDER_NOAUTH" "d['code']")" = "IDN-2001" ] \
  && ok "无令牌下单返回 IDN-2001" || bad "下单鉴权异常：$ORDER_NOAUTH"
ORDER_REVOKED=$(curl -s -X POST "$BASE/orders" -H "Authorization: Bearer $AT" \
  -H "Idempotency-Key: $ORDER_KEY" -H 'Content-Type: application/json' -d "$ORDER_BODY")
[ "$(json_get "$ORDER_REVOKED" "d['code']")" = "IDN-2001" ] \
  && ok "已吊销令牌下单被拒" || bad "order 吊销检查异常：$ORDER_REVOKED"

ORDER_CREATE_CODE=$(curl -s -o /tmp/e2e-order-create.json -w "%{http_code}" -X POST "$BASE/orders" \
  -H "Authorization: Bearer $ORDER_AT" -H 'X-User-Id: forged-user' \
  -H "Idempotency-Key: $ORDER_KEY" -H 'Content-Type: application/json' -d "$ORDER_BODY")
ORDER_CREATE=$(cat /tmp/e2e-order-create.json)
ORDER_ID=$(json_get "$ORDER_CREATE" "d['data']['orderId']")
[ "$ORDER_CREATE_CODE" = "201" ] && [ -n "$ORDER_ID" ] \
  && ok "经 Nginx→APISIX 创建订单返回 201" || bad "创建订单异常：HTTP $ORDER_CREATE_CODE $ORDER_CREATE"
[ "$(json_get "$ORDER_CREATE" "d['data']['status']")" = "STOCK_RESERVED" ] \
  && [ "$(json_get "$ORDER_CREATE" "d['data']['totalAmount']")" = "19900" ] \
  && [ "$(json_get "$ORDER_CREATE" "d['data']['payableAmount']")" = "19900" ] \
  && ok "catalog gRPC 真实价格快照为 19900，库存预占成功" || bad "订单金额/状态异常：$ORDER_CREATE"

ORDER_DB=$(pg_query order "SELECT status||','||total_amount||','||payable_amount FROM orders WHERE order_id='${ORDER_ID}'")
[ "$ORDER_DB" = "STOCK_RESERVED,19900,19900" ] \
  && ok "PostgreSQL 订单状态与金额真实持久化" || bad "订单数据库状态异常：$ORDER_DB"
ORDER_ITEM_DB=$(pg_query order "SELECT sku_name||','||unit_price_amount||','||quantity FROM order_items WHERE order_id='${ORDER_ID}' AND sku_id='10001-1'")
[ "$ORDER_ITEM_DB" = "无线降噪耳机 黑色,9950,2" ] \
  && ok "订单明细保存真实 SKU 名称和单价快照" || bad "订单明细快照异常：$ORDER_ITEM_DB"
ORDER_STOCK_AFTER=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
ORDER_RESERVED_AFTER=$(pg_query inventory "SELECT reserved FROM stocks WHERE sku_id='10001-1'")
if [[ "$ORDER_STOCK_BEFORE" =~ ^[0-9]+$ ]] && [[ "$ORDER_RESERVED_BEFORE" =~ ^[0-9]+$ ]] \
    && [ "$ORDER_STOCK_AFTER" = "$((ORDER_STOCK_BEFORE - 2))" ] \
    && [ "$ORDER_RESERVED_AFTER" = "$((ORDER_RESERVED_BEFORE + 2))" ]; then
  ok "inventory gRPC 条件更新真实扣减可售并增加预占"
else
  bad "库存更新异常：available=${ORDER_STOCK_BEFORE}→${ORDER_STOCK_AFTER} reserved=${ORDER_RESERVED_BEFORE}→${ORDER_RESERVED_AFTER}"
fi
ORDER_RESERVATION=$(pg_query inventory "SELECT status FROM stock_reservations WHERE order_id='${ORDER_ID}'")
[ "$ORDER_RESERVATION" = "RESERVED" ] \
  && ok "库存预占记录与 orderId 关联" || bad "预占记录异常：$ORDER_RESERVATION"

if wait_order_outbox "$ORDER_ID" "novashop.order.order.created.v1"; then
  ok "order.created Outbox 已标记 PUBLISHED"
else
  bad "order.created Outbox 未及时投递"
fi
[ "$(kafka_has_order novashop.order.order.created.v1 "$ORDER_ID")" = "True" ] \
  && ok "Kafka 中可见真实 order.created CloudEvent" || bad "Kafka 未查到 order.created"

ORDER_DETAIL=$(curl -s "$BASE/orders/$ORDER_ID" -H "Authorization: Bearer $ORDER_AT")
[ "$(json_get "$ORDER_DETAIL" "d['data']['items'][0]['unitPriceAmount']")" = "9950" ] \
  && [ "$(json_get "$ORDER_DETAIL" "d['data']['items'][0]['subtotalAmount']")" = "19900" ] \
  && ok "GET 订单详情返回真实明细快照" || bad "订单详情异常：$ORDER_DETAIL"
ORDER_FORBIDDEN=$(curl -s "$BASE/orders/$ORDER_ID" -H "Authorization: Bearer $NEWAT")
[ "$(json_get "$ORDER_FORBIDDEN" "d['code']")" = "COM-1003" ] \
  && ok "其他用户读取订单返回 COM-1003" || bad "订单归属校验异常：$ORDER_FORBIDDEN"

echo ""
echo "TC-05 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01～TC-04）"
echo "==================================================================="
echo "TC-06 下单幂等"
echo "-------------------------------------------------------------------"

ORDER_REPLAY_CODE=$(curl -s -o /tmp/e2e-order-replay.json -w "%{http_code}" -X POST "$BASE/orders" \
  -H "Authorization: Bearer $ORDER_AT" -H "Idempotency-Key: $ORDER_KEY" \
  -H 'Content-Type: application/json' -d "$ORDER_BODY")
ORDER_REPLAY=$(cat /tmp/e2e-order-replay.json)
ORDER_REPLAY_ID=$(json_get "$ORDER_REPLAY" "d['data']['orderId']")
[ "$ORDER_REPLAY_CODE" = "201" ] && [ "$ORDER_REPLAY_ID" = "$ORDER_ID" ] \
  && ok "同键同请求返回同一 orderId" || bad "订单幂等重放异常：HTTP $ORDER_REPLAY_CODE $ORDER_REPLAY"
ORDER_STOCK_REPLAY=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
ORDER_COUNT=$(pg_query order "SELECT count(*) FROM orders WHERE user_id='${ORDER_USER}' AND idempotency_key='${ORDER_KEY}'")
[ "$ORDER_STOCK_REPLAY" = "$ORDER_STOCK_AFTER" ] && [ "$ORDER_COUNT" = "1" ] \
  && ok "重放不产生第二单且不重复扣库存" || bad "重放产生副作用：orders=$ORDER_COUNT stock=$ORDER_STOCK_REPLAY"

ORDER_CONFLICT_BODY='{"items":[{"skuId":"10001-1","quantity":3}],"addressId":"90001","couponId":null,"remark":"E2E checkout"}'
ORDER_CONFLICT=$(curl -s -X POST "$BASE/orders" -H "Authorization: Bearer $ORDER_AT" \
  -H "Idempotency-Key: $ORDER_KEY" -H 'Content-Type: application/json' -d "$ORDER_CONFLICT_BODY")
[ "$(json_get "$ORDER_CONFLICT" "d['code']")" = "ORD-5003" ] \
  && ok "同键异请求返回 ORD-5003" || bad "幂等请求哈希冲突异常：$ORDER_CONFLICT"
ORDER_STOCK_CONFLICT=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
[ "$ORDER_STOCK_CONFLICT" = "$ORDER_STOCK_AFTER" ] \
  && ok "幂等冲突不改变库存" || bad "冲突请求扣减库存：$ORDER_STOCK_CONFLICT"

cleanup_order "$ORDER_ID"
if [ "$ORDER_REPLAY_ID" != "$ORDER_ID" ]; then
  cleanup_order "$ORDER_REPLAY_ID"
fi
ORDER_CLEANED=$(pg_query order "SELECT count(*) FROM orders WHERE order_id IN ('${ORDER_ID}','${ORDER_REPLAY_ID}')")
RESERVATION_CLEANED=$(pg_query inventory "SELECT count(*) FROM stock_reservations WHERE order_id IN ('${ORDER_ID}','${ORDER_REPLAY_ID}')")
[ "$ORDER_CLEANED" = "0" ] && [ "$RESERVATION_CLEANED" = "0" ] \
  && ok "测试订单与预占数据已清理，库存已恢复" || bad "测试数据清理失败"

echo ""
echo "TC-06 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01～TC-05）"
echo "==================================================================="
echo "TC-07 库存不足与批量预占回滚"
echo "-------------------------------------------------------------------"

TC07_KEY="order-e2e-${SUFFIX}-000000000002"
TC07_BODY='{"items":[{"skuId":"10001-1","quantity":1},{"skuId":"10002-1","quantity":1}],"addressId":"90001","couponId":null}'
TC07_POSITIVE_BEFORE=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
TC07_POSITIVE_RESERVED_BEFORE=$(pg_query inventory "SELECT reserved FROM stocks WHERE sku_id='10001-1'")
TC07_ZERO_BEFORE=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10002-1'")
TC07_ZERO_RESERVED=$(pg_query inventory "SELECT reserved FROM stocks WHERE sku_id='10002-1'")
pg_query inventory "UPDATE stocks SET available=0 WHERE sku_id='10002-1'" >/dev/null
TC07_CODE=$(curl -s -o /tmp/e2e-order-stock.json -w "%{http_code}" -X POST "$BASE/orders" \
  -H "Authorization: Bearer $ORDER_AT" -H "Idempotency-Key: $TC07_KEY" \
  -H 'Content-Type: application/json' -d "$TC07_BODY")
TC07_RESPONSE=$(cat /tmp/e2e-order-stock.json)
[ "$TC07_CODE" = "409" ] && [ "$(json_get "$TC07_RESPONSE" "d['code']")" = "INV-4001" ] \
  && ok "库存不足返回 409 + INV-4001" || bad "库存不足响应异常：HTTP $TC07_CODE $TC07_RESPONSE"
TC07_ORDER_ID=$(pg_query order "SELECT order_id FROM orders WHERE user_id='${ORDER_USER}' AND idempotency_key='${TC07_KEY}'")
TC07_STATUS=$(pg_query order "SELECT status||','||close_reason FROM orders WHERE order_id='${TC07_ORDER_ID}'")
[ "$TC07_STATUS" = "CLOSED,STOCK_INSUFFICIENT" ] \
  && ok "库存不足订单已 CLOSED 并记录原因" || bad "失败订单状态异常：$TC07_STATUS"
TC07_POSITIVE_AFTER=$(pg_query inventory "SELECT available||','||reserved FROM stocks WHERE sku_id='10001-1'")
TC07_ZERO_AFTER=$(pg_query inventory "SELECT available||','||reserved FROM stocks WHERE sku_id='10002-1'")
TC07_RESERVATIONS=$(pg_query inventory "SELECT count(*) FROM stock_reservations WHERE order_id='${TC07_ORDER_ID}'")
[ "$TC07_POSITIVE_AFTER" = "${TC07_POSITIVE_BEFORE},${TC07_POSITIVE_RESERVED_BEFORE}" ] \
  && [ "$TC07_ZERO_AFTER" = "0,${TC07_ZERO_RESERVED}" ] && [ "$TC07_RESERVATIONS" = "0" ] \
  && ok "多 SKU 任一不足时库存与预占整批回滚" || bad "存在部分扣减或脏预占：positive=${TC07_POSITIVE_BEFORE},${TC07_POSITIVE_RESERVED_BEFORE}→${TC07_POSITIVE_AFTER} zero=$TC07_ZERO_AFTER reservations=$TC07_RESERVATIONS"

if wait_order_outbox "$TC07_ORDER_ID" "novashop.order.order.closed.v1"; then
  ok "库存不足 order.closed Outbox 已投递"
else
  bad "order.closed Outbox 未及时投递"
fi
[ "$(kafka_has_order novashop.order.order.closed.v1 "$TC07_ORDER_ID")" = "True" ] \
  && ok "Kafka 中可见 STOCK_INSUFFICIENT 关单事件" || bad "Kafka 未查到 order.closed"
TC07_REPLAY=$(curl -s -X POST "$BASE/orders" -H "Authorization: Bearer $ORDER_AT" \
  -H "Idempotency-Key: $TC07_KEY" -H 'Content-Type: application/json' -d "$TC07_BODY")
[ "$(json_get "$TC07_REPLAY" "d['code']")" = "INV-4001" ] \
  && ok "库存不足同键重放保持原 409，不重复建单" || bad "失败订单重放异常：$TC07_REPLAY"

cleanup_order "$TC07_ORDER_ID"
pg_query inventory "UPDATE stocks SET available=${TC07_ZERO_BEFORE} WHERE sku_id='10002-1'" >/dev/null
TC07_RESTORED=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10002-1'")
[ "$TC07_RESTORED" = "$TC07_ZERO_BEFORE" ] \
  && ok "零库存测试数据已恢复" || bad "库存恢复失败：$TC07_RESTORED"

echo ""
echo "TC-07 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01～TC-06）"
echo "==================================================================="
echo "TC-08 支付发起与回调（payment 垂直切片）"
echo "-------------------------------------------------------------------"

TC08_KEY="order-e2e-${SUFFIX}-000000000003"
TC08_BODY='{"items":[{"skuId":"10001-1","quantity":2}],"addressId":"90001","couponId":null,"remark":"E2E payment"}'
TC08_STOCK_BEFORE=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")

TC08_CREATE=$(curl -s -X POST "$BASE/orders" -H "Authorization: Bearer $ORDER_AT" \
  -H "Idempotency-Key: $TC08_KEY" -H 'Content-Type: application/json' -d "$TC08_BODY")
TC08_ORDER_ID=$(json_get "$TC08_CREATE" "d['data']['orderId']")
[ -n "$TC08_ORDER_ID" ] && ok "TC-08 创建订单成功（STOCK_RESERVED）" || bad "TC-08 创建订单失败：$TC08_CREATE"

# 非归属用户发起支付必须按 AC-1 返回 401，且不得创建支付单或推进订单。
TC08_OTHER_PAY_CODE=$(curl -s -o /tmp/e2e-tc08-other-pay.json -w "%{http_code}" -X POST \
  "$BASE/orders/$TC08_ORDER_ID/pay" -H "Authorization: Bearer $NEWAT")
TC08_OTHER_PAY=$(cat /tmp/e2e-tc08-other-pay.json)
[ "$TC08_OTHER_PAY_CODE" = "401" ] && [ "$(json_get "$TC08_OTHER_PAY" "d['code']")" = "IDN-2001" ] \
  && ok "非归属用户发起支付返回 401" || bad "非归属支付鉴权异常：HTTP $TC08_OTHER_PAY_CODE $TC08_OTHER_PAY"
TC08_OTHER_STATE=$(pg_query order "SELECT status||','||COALESCE(payment_id,'') FROM orders WHERE order_id='${TC08_ORDER_ID}'")
[ "$TC08_OTHER_STATE" = "STOCK_RESERVED," ] \
  && ok "非归属支付请求无订单/支付单副作用" || bad "非归属支付产生副作用：$TC08_OTHER_STATE"

# --- 1. 发起支付 ---
TC08_PAY_CODE=$(curl -s -o /tmp/e2e-tc08-pay.json -w "%{http_code}" -X POST "$BASE/orders/$TC08_ORDER_ID/pay" \
  -H "Authorization: Bearer $ORDER_AT")
TC08_PAY=$(cat /tmp/e2e-tc08-pay.json)
TC08_PAYMENT_ID=$(json_get "$TC08_PAY" "d['data']['paymentId']")
[ "$TC08_PAY_CODE" = "201" ] && [ -n "$TC08_PAYMENT_ID" ] \
  && ok "POST /orders/{id}/pay 返回 201 与 paymentId" || bad "发起支付异常：HTTP $TC08_PAY_CODE $TC08_PAY"
[ "$(json_get "$TC08_PAY" "d['data']['status']")" = "PENDING" ] \
  && [ "$(json_get "$TC08_PAY" "d['data']['amount']")" = "19900" ] \
  && ok "PaymentIntentView 状态 PENDING、金额 19900" || bad "支付意图异常：$TC08_PAY"
TC08_ORDER_PAYING=$(pg_query order "SELECT status||','||payment_id FROM orders WHERE order_id='${TC08_ORDER_ID}'")
[ "$(echo "$TC08_ORDER_PAYING" | cut -d, -f1)" = "PAYING" ] && [ -n "$(echo "$TC08_ORDER_PAYING" | cut -d, -f2)" ] \
  && ok "订单已流转 PAYING 并记录 paymentId" || bad "订单支付状态异常：$TC08_ORDER_PAYING"

# --- 2. 回调安全：错误签名 → PAY-6003，且不改变 PENDING ---
TC08_TS=$(date +%s)
TC08_BAD_NONCE="tc08-bad-${TC08_TS}-${RANDOM}"
TC08_BAD_BODY="{\"channelTxnId\":\"txn-tc08-bad\",\"paymentId\":\"$TC08_PAYMENT_ID\",\"amount\":19900,\"currency\":\"CNY\",\"status\":\"SUCCESS\",\"paidAt\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\"}"
TC08_BAD_CODE=$(curl -s -o /tmp/e2e-tc08-bad.json -w "%{http_code}" -X POST "$BASE/payments/callback/MOCK" \
  -H "X-Timestamp: $TC08_TS" -H "X-Nonce: $TC08_BAD_NONCE" \
  -H "X-Signature: 0000000000000000000000000000000000000000000000000000000000000000" \
  -H 'Content-Type: application/json' -d "$TC08_BAD_BODY")
TC08_BAD=$(cat /tmp/e2e-tc08-bad.json)
[ "$TC08_BAD_CODE" = "400" ] && [ "$(json_get "$TC08_BAD" "d['code']")" = "PAY-6003" ] \
  && ok "错误签名回调被拒（PAY-6003）" || bad "错误签名未拦截：HTTP $TC08_BAD_CODE $TC08_BAD"
[ "$(pg_query payment "SELECT status FROM payments WHERE payment_id='${TC08_PAYMENT_ID}'")" = "PENDING" ] \
  && ok "签名失败不改变支付单状态（仍 PENDING）" || bad "签名失败产生副作用"

# --- 3. 回调安全：时间戳超窗 → 400，且不改变 PENDING ---
TC08_OLD_TS=$(( $(date +%s) - 600 ))
TC08_OLD_NONCE="tc08-old-${TC08_OLD_TS}-${RANDOM}"
TC08_OLD_BODY="{\"channelTxnId\":\"txn-tc08-old\",\"paymentId\":\"$TC08_PAYMENT_ID\",\"amount\":19900,\"currency\":\"CNY\",\"status\":\"SUCCESS\",\"paidAt\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\"}"
TC08_OLD_SIG=$(sign_callback "$TC08_OLD_TS" "$TC08_OLD_NONCE" "$TC08_OLD_BODY")
TC08_OLD_CODE=$(curl -s -o /tmp/e2e-tc08-old.json -w "%{http_code}" -X POST "$BASE/payments/callback/MOCK" \
  -H "X-Timestamp: $TC08_OLD_TS" -H "X-Nonce: $TC08_OLD_NONCE" -H "X-Signature: $TC08_OLD_SIG" \
  -H 'Content-Type: application/json' -d "$TC08_OLD_BODY")
[ "$TC08_OLD_CODE" = "400" ] \
  && ok "超窗时间戳回调被拒（400）" || bad "时间戳窗口未拦截：HTTP $TC08_OLD_CODE"
[ "$(pg_query payment "SELECT status FROM payments WHERE payment_id='${TC08_PAYMENT_ID}'")" = "PENDING" ] \
  && ok "超窗回调不改变支付单状态" || bad "超窗回调产生副作用"

# --- 4. 正确签名回调 → 200 ---
TC08_OK_TS=$(date +%s)
TC08_OK_NONCE="tc08-ok-${TC08_OK_TS}-${RANDOM}"
TC08_OK_TXN="txn-tc08-${TC08_OK_TS}"
TC08_OK_BODY="{\"channelTxnId\":\"$TC08_OK_TXN\",\"paymentId\":\"$TC08_PAYMENT_ID\",\"amount\":19900,\"currency\":\"CNY\",\"status\":\"SUCCESS\",\"paidAt\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\"}"
TC08_OK_SIG=$(sign_callback "$TC08_OK_TS" "$TC08_OK_NONCE" "$TC08_OK_BODY")
TC08_CB_CODE=$(curl -s -o /tmp/e2e-tc08-cb.json -w "%{http_code}" -X POST "$BASE/payments/callback/MOCK" \
  -H "X-Timestamp: $TC08_OK_TS" -H "X-Nonce: $TC08_OK_NONCE" -H "X-Signature: $TC08_OK_SIG" \
  -H 'Content-Type: application/json' -d "$TC08_OK_BODY")
TC08_CB=$(cat /tmp/e2e-tc08-cb.json)
[ "$TC08_CB_CODE" = "200" ] && [[ "$TC08_CB" == *'"code":"OK"'* ]] \
  && ok "正确签名回调返回 200" || bad "回调失败：HTTP $TC08_CB_CODE $TC08_CB"

# --- 5. 异步链路：Outbox 投递 + 订单 PAID ---
if wait_payment_outbox "$TC08_PAYMENT_ID"; then
  ok "payment.succeeded Outbox 已投递"
else
  bad "payment.succeeded Outbox 未及时投递"
fi
if wait_order_status "$TC08_ORDER_ID" "PAID"; then
  ok "订单已异步流转 PAID（消费 payment.succeeded）"
else
  bad "订单未流转 PAID"
fi
TC08_PAY_STATUS=$(pg_query payment "SELECT status||','||channel_txn_id FROM payments WHERE payment_id='${TC08_PAYMENT_ID}'")
[ "$(echo "$TC08_PAY_STATUS" | cut -d, -f1)" = "SUCCEEDED" ] && [ -n "$(echo "$TC08_PAY_STATUS" | cut -d, -f2)" ] \
  && ok "支付单 SUCCEEDED 并记录渠道交易号" || bad "支付单状态异常：$TC08_PAY_STATUS"
TC08_ORDER_PAID=$(pg_query order "SELECT status||','||paid_at FROM orders WHERE order_id='${TC08_ORDER_ID}'")
[ "$(echo "$TC08_ORDER_PAID" | cut -d, -f1)" = "PAID" ] && [ -n "$(echo "$TC08_ORDER_PAID" | cut -d, -f2)" ] \
  && ok "订单 PAID 且 paid_at 非空" || bad "订单支付状态异常：$TC08_ORDER_PAID"

# --- 6. 库存扣减：reserved 清零，available 不变（扣减仅清预占）---
TC08_STOCK_AFTER=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
TC08_RESERVED_AFTER=$(pg_query inventory "SELECT reserved FROM stocks WHERE sku_id='10001-1'")
if [ "$TC08_STOCK_AFTER" = "$((TC08_STOCK_BEFORE - 2))" ] && [ "$TC08_RESERVED_AFTER" = "0" ]; then
  ok "回调后库存扣减完成：reserved=0，available 已在预占时扣减"
else
  bad "库存扣减异常：available=${TC08_STOCK_BEFORE}→${TC08_STOCK_AFTER} reserved=→${TC08_RESERVED_AFTER}"
fi

# --- 7. Kafka 两个事件可见 + GET 详情含 paidAt ---
[ "$(kafka_has_order novashop.payment.payment.succeeded.v1 "$TC08_ORDER_ID")" = "True" ] \
  && ok "Kafka 可见 payment.succeeded 事件" || bad "Kafka 未查到 payment.succeeded"
[ "$(kafka_has_order novashop.order.order.paid.v1 "$TC08_ORDER_ID")" = "True" ] \
  && ok "Kafka 可见 order.paid 事件" || bad "Kafka 未查到 order.paid"
TC08_DETAIL=$(curl -s "$BASE/orders/$TC08_ORDER_ID" -H "Authorization: Bearer $ORDER_AT")
[ -n "$(json_get "$TC08_DETAIL" "d['data']['paidAt']")" ] \
  && ok "GET 订单详情含 paidAt" || bad "订单详情缺少 paidAt：$TC08_DETAIL"

# --- 8. GET 支付单真实查询（存在 200 / 不存在 PAY-6002）---
TC08_GET_OK=$(curl -s "$BASE/payments/$TC08_PAYMENT_ID" -H "Authorization: Bearer $ORDER_AT")
[ "$(json_get "$TC08_GET_OK" "d['data']['status']")" = "SUCCEEDED" ] \
  && ok "GET /payments/{id} 返回 SUCCEEDED" || bad "查询支付单异常：$TC08_GET_OK"
TC08_GET_MISS=$(curl -s "$BASE/payments/0000000000000000000" -H "Authorization: Bearer $ORDER_AT")
[ "$(json_get "$TC08_GET_MISS" "d['code']")" = "PAY-6002" ] \
  && ok "不存在支付单返回 PAY-6002" || bad "支付单 404 异常：$TC08_GET_MISS"

cleanup_paid_order "$TC08_ORDER_ID"
echo ""
echo "TC-08 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01～TC-07）"
echo "==================================================================="
echo "TC-09 支付回调幂等"
echo "-------------------------------------------------------------------"

TC09_KEY="order-e2e-${SUFFIX}-000000000004"
TC09_BODY='{"items":[{"skuId":"10001-1","quantity":1}],"addressId":"90001","couponId":null,"remark":"E2E idempotency"}'
TC09_STOCK_BEFORE=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
TC09_CREATE=$(curl -s -X POST "$BASE/orders" -H "Authorization: Bearer $ORDER_AT" \
  -H "Idempotency-Key: $TC09_KEY" -H 'Content-Type: application/json' -d "$TC09_BODY")
TC09_ORDER_ID=$(json_get "$TC09_CREATE" "d['data']['orderId']")
TC09_PAY=$(curl -s -X POST "$BASE/orders/$TC09_ORDER_ID/pay" -H "Authorization: Bearer $ORDER_AT")
TC09_PAYMENT_ID=$(json_get "$TC09_PAY" "d['data']['paymentId']")
[ -n "$TC09_PAYMENT_ID" ] && ok "TC-09 创建订单并发起支付" || bad "TC-09 支付发起失败：$TC09_PAY"

TC09_TS=$(date +%s)
TC09_NONCE="tc09-replay-${TC09_TS}-${RANDOM}"
TC09_TXN="txn-tc09-${TC09_TS}"
TC09_CB_BODY="{\"channelTxnId\":\"$TC09_TXN\",\"paymentId\":\"$TC09_PAYMENT_ID\",\"amount\":9950,\"currency\":\"CNY\",\"status\":\"SUCCESS\",\"paidAt\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\"}"
TC09_SIG=$(sign_callback "$TC09_TS" "$TC09_NONCE" "$TC09_CB_BODY")
# 同报文（同 channelTxnId + 同 nonce + 同时间戳）重复回调 3 次
TC09_ALL_OK=1
for n in 1 2 3; do
  TC09_C=$(curl -s -o /tmp/e2e-tc09-cb.json -w "%{http_code}" -X POST "$BASE/payments/callback/MOCK" \
    -H "X-Timestamp: $TC09_TS" -H "X-Nonce: $TC09_NONCE" -H "X-Signature: $TC09_SIG" \
    -H 'Content-Type: application/json' -d "$TC09_CB_BODY")
  TC09_B=$(cat /tmp/e2e-tc09-cb.json)
  if [ "$TC09_C" != "200" ] || [[ "$TC09_B" != *'"code":"OK"'* ]]; then
    TC09_ALL_OK=0
    echo "    第 $n 次回调异常：HTTP $TC09_C $TC09_B"
  fi
done
[ "$TC09_ALL_OK" = "1" ] && ok "同报文重复回调 3 次均返回 200（幂等）" || bad "回调幂等失败"

wait_order_status "$TC09_ORDER_ID" "PAID" >/dev/null
sleep 1
TC09_PAY_CNT=$(pg_query payment "SELECT count(*) FROM outbox_event WHERE aggregate_id='${TC09_PAYMENT_ID}' AND event_type='novashop.payment.payment.succeeded.v1'")
TC09_ORD_CNT=$(pg_query order "SELECT count(*) FROM outbox_event WHERE aggregate_id='${TC09_ORDER_ID}' AND event_type='novashop.order.order.paid.v1'")
[ "$TC09_PAY_CNT" = "1" ] && [ "$TC09_ORD_CNT" = "1" ] \
  && ok "幂等回调只产生 1 条 payment.succeeded + 1 条 order.paid 流水" \
  || bad "流水重复：payment=$TC09_PAY_CNT order=$TC09_ORD_CNT"

TC09_STOCK_AFTER=$(pg_query inventory "SELECT available FROM stocks WHERE sku_id='10001-1'")
TC09_RESERVED_AFTER=$(pg_query inventory "SELECT reserved FROM stocks WHERE sku_id='10001-1'")
if [ "$TC09_STOCK_AFTER" = "$((TC09_STOCK_BEFORE - 1))" ] && [ "$TC09_RESERVED_AFTER" = "0" ]; then
  ok "幂等回调不重复扣减库存：扣减仅一次"
else
  bad "库存重复扣减：available=${TC09_STOCK_BEFORE}→${TC09_STOCK_AFTER} reserved=→${TC09_RESERVED_AFTER}"
fi
[ "$(kafka_count_order novashop.payment.payment.succeeded.v1 "$TC09_ORDER_ID")" = "1" ] \
  && ok "Kafka 中 TC-09 仅 1 条 payment.succeeded" || bad "Kafka 出现重复 payment.succeeded"

cleanup_paid_order "$TC09_ORDER_ID"
echo ""
echo "TC-09 结果：PASS=${pass}  FAIL=${fail}（累计，含 TC-01～TC-08）"
echo "==================================================================="
echo "TC-10..TC-15: NOT IMPLEMENTED"
cat <<'EOF'
  待各服务垂直切片落地后实现：
  - 限流 / 熔断                     → TC-10 / TC-11
  - notification 事件消费           → TC-12
  - OTel 全链路埋点                 → TC-13
  - 缓存与一致性补充用例             → TC-14
  - Minikube 滚动发布               → TC-15（compose 模式不适用）
EOF

if [ "$fail" -gt 0 ]; then
  echo "RESULT: FAIL"
  exit 40
fi
echo "RESULT: PASS (TC-01..TC-09 verified, TC-10..TC-15 not implemented)"
exit 0
