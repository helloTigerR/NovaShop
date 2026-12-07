#!/usr/bin/env bash
# =============================================================================
# E2E 端到端用例（docs/08 §7，TC-01..TC-15）。
#
# 当前进度：
#   TC-01 用户登录   — 已实现（identity 垂直切片：JPA + BCrypt + RS256 JWT + Redis 令牌）
#                      并附带注册/刷新轮换/登出吊销等同一链路的真实断言。
#   TC-02..TC-15     — NOT IMPLEMENTED，待对应服务垂直切片落地。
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
echo "TC-02..TC-15: NOT IMPLEMENTED"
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
echo "RESULT: PASS (TC-01 verified, TC-02..TC-15 not implemented)"
exit 0
