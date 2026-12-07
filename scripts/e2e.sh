#!/usr/bin/env bash
# =============================================================================
# E2E 端到端用例（docs/08 §7，TC-01..TC-15）。
#
# 当前进度：
#   TC-01 用户登录   — 已实现（identity 垂直切片：JPA + BCrypt + RS256 JWT + Redis 令牌）
#   TC-02 商品详情   — 已实现（catalog 垂直切片：JPA + Redis 缓存 + Outbox 事件 + 乐观锁）
#   TC-03..TC-15     — NOT IMPLEMENTED，待对应服务垂直切片落地。
#
# 调用路径：宿主 → Nginx:80 → APISIX → identity:8082（真实用户路径，非直连容器）。
# 退出码：0 = 已实现用例全部通过；40 = 有用例失败（docs/08 §3.1）。
# =============================================================================
set -uo pipefail

MODE="${1:-compose}"
PROFILE="${2:-core}"
BASE="${E2E_BASE_URL:-http://127.0.0.1}/api/v1"

fail=0
pass=0

ok()   { echo "  [PASS] $1"; pass=$((pass + 1)); }
bad()  { echo "  [FAIL] $1"; fail=$((fail + 1)); }

# json_get <json> <python-expr-on-data>
json_get() { python3 -c "import sys,json; d=json.load(sys.stdin); print($2)" 2>/dev/null <<<"$1"; }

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
echo "TC-03..TC-15: NOT IMPLEMENTED"
cat <<'EOF'
  待各服务垂直切片落地后实现：
  - catalog 商品 CRUD + 缓存        → TC-02 / TC-14
  - search CDC 同步 + 检索          → TC-03
  - cart Redis 增删改查             → TC-04
  - order 下单 Saga + 幂等          → TC-05 / TC-06 / TC-07
  - payment 回调验签 + 幂等         → TC-08 / TC-09
  - 限流 / 熔断                     → TC-10 / TC-11
  - notification 事件消费           → TC-12
  - OTel 全链路埋点                 → TC-13
  - Minikube 滚动发布               → TC-15（compose 模式不适用）
EOF

if [ "$fail" -gt 0 ]; then
  echo "RESULT: FAIL"
  exit 40
fi
echo "RESULT: PASS (TC-01 identity + TC-02 catalog verified, TC-03..TC-15 not implemented)"
exit 0
