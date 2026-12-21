#!/usr/bin/env bash
# 默认验证四笔购买。--failure 额外停掉两个商品实例，再检查同一件商品。
set -euo pipefail
cd "$(dirname "$0")/.."
gateway=${GATEWAY_URL:-http://127.0.0.1:18088}
suffix="$(date +%s)$RANDOM"
password="Demo-$suffix"
token=""
restore=0

cleanup() {
  local result=$?
  if [[ $restore == 1 ]]; then
    echo "恢复两个商品实例…"
    docker compose start product-service product-service-replica
  fi
  exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

api() {
  local path=$1
  local args=(-fsS --max-time 15 -H 'Content-Type: application/json')
  if [[ -n $token ]]; then args+=(-H "Authorization: Bearer $token"); fi
  if [[ $# == 2 ]]; then args+=(-d "$2"); fi
  curl "${args[@]}" "$gateway/api/$path"
}

login() {
  local credentials="{\"studentId\":\"$1$suffix\",\"password\":\"$password\"}"
  api users "$(jq -c --arg name "测试$1" '. + {nickname:$name}' <<<"$credentials")" >/dev/null
  api auth/login "$credentials"
}

publish() {
  local id
  id=$(api products "{\"title\":\"Week08-$suffix-$1\",\"price\":10,\"category\":\"TEXTBOOK\",\"conditionLevel\":\"GOOD\",\"sellerId\":$seller}" | jq -er .id)
  api "products/$id/approve" '{}' | jq -er 'select(.status=="ON_SALE") | .id'
}

buy() {
  api purchases "{\"productId\":$1,\"buyerId\":$buyer}" |
    jq -ec --argjson id "$1" 'select(.id==$id and .status=="SOLD") | {id,status}'
}

# 商品应用停机时仍能直接读取 MySQL。比较整行，避免只看 HTTP 状态码。
snapshot() {
  [[ $id =~ ^[0-9]+$ ]] || return 1
  docker compose exec -T mysql-product sh -c '
    MYSQL_PWD="$DB_PASSWORD" mysql -u "$DB_NAME" "$MYSQL_DATABASE" -BN -e "$1"
  ' sh "SELECT * FROM t_product WHERE id=$id AND status='ON_SALE'"
}

check_status() {
  api "products/$id" | jq -e --argjson id "$id" --arg status "$1" 'select(.id==$id and .status==$status)' >/dev/null
}

failure_test() {
  local id before code
  for service in product-service product-service-replica; do
    docker compose ps --status running --services | grep -Fxq "$service" || {
      echo "请先启动两个商品实例"; return 1
    }
  done
  token=$seller_token
  id=$(publish failure)
  token=$buyer_token
  check_status ON_SALE
  before=$(snapshot)
  [[ -n $before ]]
  echo "商品 $id 在售，已记录数据库快照"
  restore=1
  docker compose stop product-service product-service-replica
  code=$(curl -sS --max-time 20 -o /dev/null -w '%{http_code}' \
    -H "Authorization: Bearer $token" -H 'Content-Type: application/json' \
    -d "{\"productId\":$id,\"buyerId\":$buyer}" "$gateway/api/purchases")
  echo "停机后购买返回 HTTP $code"
  [[ $code == 503 ]]
  [[ $(snapshot) == "$before" ]]
  echo "停机期间商品 $id 整行未变化"
  docker compose start product-service product-service-replica
  restore=0
  # 只重试查询，避免重复提交购买。
  local deadline=$((SECONDS+120))
  until check_status ON_SALE 2>/dev/null; do
    if (( SECONDS >= deadline )); then echo "等待恢复超时"; return 1; fi
    sleep 2
  done
  [[ $(snapshot) == "$before" ]]
  echo "恢复后读回同一商品 ${id}，仍在售"
  buy "$id"
  check_status SOLD
  echo "购买成功，重新查询确认商品 $id 已售出"
}

seller_login=$(login S)
buyer_login=$(login B)
seller=$(jq -er .userId <<<"$seller_login")
buyer=$(jq -er .userId <<<"$buyer_login")
seller_token=$(jq -er .accessToken <<<"$seller_login")
buyer_token=$(jq -er .accessToken <<<"$buyer_login")
for i in 1 2 3 4; do
  token=$seller_token
  product=$(publish "$i")
  token=$buyer_token
  buy "$product"
done
if [[ ${1:-} == --failure || ${VERIFY_FAILURE:-0} == 1 ]]; then failure_test; fi
