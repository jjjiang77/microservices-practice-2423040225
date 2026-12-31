#!/usr/bin/env bash
set -euo pipefail
# Week10 配置中心验证脚本：
#   1) 登录 Nacos，确保 dev / test 命名空间存在
#   2) 发布共享配置与服务专属配置（dev、test 两套）
#   3) 校验三个服务确实读到了 dev 配置
#   4) 修改配置，验证动态刷新（无需重启、无需重新打包）
# 需要仓库根目录的 .env（NACOS_USERNAME / NACOS_PASSWORD）。

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
if [ -f .env ]; then
  set -a
  # shellcheck disable=SC1091
  . ./.env
  set +a
fi

NACOS=${NACOS_SERVER_ADDR:-127.0.0.1:8848}
case "$NACOS" in http*) ;; *) NACOS="http://$NACOS" ;; esac
GROUP=${NACOS_CONFIG_GROUP:-SHANGXIAOTAO_GROUP}
PRODUCT=${PRODUCT_URL:-http://127.0.0.1:8082}
PURCHASE=${PURCHASE_URL:-http://127.0.0.1:8083}
USER=${USER_URL:-http://127.0.0.1:8081}
CHECKS=0
FAILS=0

pass() { CHECKS=$((CHECKS + 1)); printf 'PASS  %s\n' "$1"; }
fail() { CHECKS=$((CHECKS + 1)); FAILS=$((FAILS + 1)); printf 'FAIL  %s\n' "$1"; }

login() {
  curl -s --max-time 5 -X POST "$NACOS/nacos/v3/auth/user/login" \
    --data-urlencode "username=${NACOS_USERNAME:-nacos}" \
    --data-urlencode "password=${NACOS_PASSWORD:-}" | jq -r '.accessToken // empty'
}

ensure_namespace() {
  local ns="$1" desc="$2"
  curl -s --max-time 5 "$NACOS/nacos/v3/admin/core/namespace/list" -H "Authorization: Bearer $TOKEN" \
    | jq -e --arg ns "$ns" '.data[] | select(.namespace == $ns)' >/dev/null 2>&1 && return 0
  curl -s --max-time 5 -X POST "$NACOS/nacos/v3/admin/core/namespace" -H "Authorization: Bearer $TOKEN" \
    --data-urlencode "namespaceId=$ns" --data-urlencode "namespaceName=$ns" \
    --data-urlencode "namespaceDesc=$desc" | jq -e '.code == 0' >/dev/null
}

put_config() {
  local ns="$1" data_id="$2" content="$3"
  curl -s --max-time 5 -X POST "$NACOS/nacos/v3/admin/cs/config" -H "Authorization: Bearer $TOKEN" \
    --data-urlencode "dataId=$data_id" --data-urlencode "groupName=$GROUP" \
    --data-urlencode "namespaceId=$ns" --data-urlencode "type=yaml" \
    --data-urlencode "content=$content" | jq -e '.code == 0' >/dev/null
}

wait_field() {
  local url="$1" field="$2" expect="$3" actual=""
  for _ in $(seq 1 45); do
    actual=$(curl -s --max-time 3 "$url" | jq -r ".${field} | tostring" 2>/dev/null || true)
    [ "$actual" = "$expect" ] && return 0
    sleep 1
  done
  return 1
}

# ---- 共享配置与各环境专属配置 ----
common_dev=$(cat <<'YAML'
shangxiaotao:
  env: dev
  product:
    max-price: 2000.00
    min-credit-score: 60
    max-page-size: 50
  feature:
    purchase-enabled: true
YAML
)
common_test=$(cat <<'YAML'
shangxiaotao:
  env: test
  product:
    max-price: 3000.00
    min-credit-score: 80
    max-page-size: 20
  feature:
    purchase-enabled: false
YAML
)
user_dev='shangxiaotao:
  security:
    jwt-ttl-seconds: 1800'
user_test='shangxiaotao:
  security:
    jwt-ttl-seconds: 600'
product_dev='shangxiaotao:
  product:
    page-size: 5'
product_test='shangxiaotao:
  product:
    page-size: 3'
purchase_dev='logging:
  level:
    com.zjgsu.jby.service.PurchaseService: DEBUG'
purchase_test='logging:
  level:
    com.zjgsu.jby.service.PurchaseService: INFO'

echo "== Week10 配置中心验证 =="
echo "Nacos: $NACOS  Namespace: dev/test  Group: $GROUP"

# 1. 登录
TOKEN=$(login)
if [ -n "$TOKEN" ]; then pass "Nacos 登录成功"; else fail "Nacos 登录失败（检查 .env 中的 NACOS_USERNAME/NACOS_PASSWORD）"; echo "== 结果: $CHECKS 项, $FAILS 失败 =="; exit 1; fi

# 2. 命名空间
if ensure_namespace dev "本地开发环境" && ensure_namespace test "自动测试与演示环境"; then
  pass "命名空间 dev / test 就绪"
else
  fail "命名空间创建失败"
fi

# 3. 发布两套配置
if put_config dev shangxiaotao-common-dev.yml "$common_dev" \
  && put_config dev user-service-dev.yml "$user_dev" \
  && put_config dev product-service-dev.yml "$product_dev" \
  && put_config dev purchase-service-dev.yml "$purchase_dev" \
  && put_config test shangxiaotao-common-test.yml "$common_test" \
  && put_config test user-service-test.yml "$user_test" \
  && put_config test product-service-test.yml "$product_test" \
  && put_config test purchase-service-test.yml "$purchase_test"; then
  pass "已发布 dev / test 各 4 个 Data ID"
else
  fail "配置发布失败"
fi

# 新环境先下发配置，等业务服务启动后再做动态刷新测试。
if [[ ${1:-} == --init-only ]]; then
  exit "$FAILS"
fi

# 4. 服务读取 dev 配置
if wait_field "$PRODUCT/actuator/appconfig" env dev && wait_field "$PRODUCT/actuator/appconfig" pageSize 5; then
  pass "product-service 读到 dev 配置（pageSize=5）"
else
  fail "product-service 未读到 dev 配置"
fi
if wait_field "$PURCHASE/actuator/appconfig" purchaseEnabled true; then
  pass "purchase-service 读到开关配置（purchaseEnabled=true）"
else
  fail "purchase-service 未读到开关配置"
fi
if wait_field "$USER/actuator/appconfig" env dev && wait_field "$USER/actuator/appconfig" jwtTtlSeconds 1800; then
  pass "user-service 读到 dev 配置（jwtTtlSeconds=1800）"
else
  fail "user-service 未读到 dev 配置"
fi

# 5. 动态刷新：分页大小 5 -> 2 -> 5，服务不重启
put_config dev product-service-dev.yml 'shangxiaotao:
  product:
    page-size: 2'
if wait_field "$PRODUCT/actuator/appconfig" pageSize 2; then
  size=$(curl -s "$PRODUCT/api/products" | jq -r .size)
  if [ "$size" = "2" ]; then
    pass "动态刷新生效：pageSize 5 -> 2（列表 size=${size}）"
  else
    fail "动态刷新后列表 size=${size}，期望 2"
  fi
else
  fail "pageSize 未动态刷新为 2"
fi
put_config dev product-service-dev.yml "$product_dev"
wait_field "$PRODUCT/actuator/appconfig" pageSize 5 || true

# 6. 动态刷新：购买开关 true -> false（业务接口返回 503）-> true
gateway=${GATEWAY_URL:-http://127.0.0.1:18088}
credentials=$(jq -cn --arg id "C$(date +%s)$RANDOM" '{studentId:$id,password:("Test-"+$id)}')
curl -fsS "$gateway/api/users" -H 'Content-Type: application/json' -d "$(jq '.+{nickname:"配置测试"}' <<<"$credentials")" >/dev/null
token=$(curl -fsS "$gateway/api/auth/login" -H 'Content-Type: application/json' -d "$credentials" | jq -er .accessToken)
before=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$gateway/api/purchases" -H "Authorization: Bearer $token" \
  -H 'Content-Type: application/json' -d '{"productId":999999}')
put_config dev shangxiaotao-common-dev.yml 'shangxiaotao:
  env: dev
  product:
    max-price: 2000.00
    min-credit-score: 60
    max-page-size: 50
  feature:
    purchase-enabled: false'
if wait_field "$PURCHASE/actuator/appconfig" purchaseEnabled false; then
  after=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$gateway/api/purchases" -H "Authorization: Bearer $token" \
    -H 'Content-Type: application/json' -d '{"productId":999999}')
  if [ "$before" = "404" ] && [ "$after" = "503" ]; then
    pass "动态业务开关生效：购买接口 ${before} -> ${after}（商品不存在基线为 404）"
  else
    fail "购买开关关闭后返回 ${after}，期望 503"
  fi
else
  fail "purchaseEnabled 未动态刷新为 false"
fi
put_config dev shangxiaotao-common-dev.yml "$common_dev"
wait_field "$PURCHASE/actuator/appconfig" purchaseEnabled true || true

echo "== 结果: $CHECKS 项, $FAILS 失败 =="
[ "$FAILS" -eq 0 ]
