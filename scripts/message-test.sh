#!/usr/bin/env bash
# Week11 异步消息链路测试：购买 → RabbitMQ → 通知消费者 → 查询通知。
# 用法：./scripts/message-test.sh
set -uo pipefail
cd "$(dirname "$0")/.."

user_url=${USER_URL:-http://127.0.0.1:8081}
product_url=${PRODUCT_URL:-http://127.0.0.1:18081}
purchase_url=${PURCHASE_URL:-http://127.0.0.1:8083}
notify_url=${NOTIFY_URL:-http://127.0.0.1:8084}
rabbit_api=${RABBITMQ_API:-http://127.0.0.1:15672}
queue_name=shangxiaotao.purchase.notification

suffix="$(date +%s)$RANDOM"
post() { curl -fsS --max-time 12 -H 'Content-Type: application/json' -d "$2" "$1"; }

pass=0
fail=0
check() {
  local name=$1 expected=$2 actual=$3
  if [[ "$expected" == "$actual" ]]; then
    pass=$((pass + 1))
    printf 'PASS  %-40s 期望 %-6s 实际 %s\n' "$name" "$expected" "$actual"
  else
    fail=$((fail + 1))
    printf 'FAIL  %-40s 期望 %-6s 实际 %s\n' "$name" "$expected" "$actual"
  fi
}

printf '== 异步消息链路测试 ==\n\n'

seller=$(post "$user_url/api/users" "{\"studentId\":\"MS$suffix\",\"nickname\":\"消息卖家\",\"password\":\"MsgPass123\"}" | jq -er .id) || {
  printf '创建卖家失败，请确认 user-service 已启动\n' >&2; exit 1; }
buyer=$(post "$user_url/api/users" "{\"studentId\":\"MB$suffix\",\"nickname\":\"消息买家\",\"password\":\"MsgPass123\"}" | jq -er .id) || {
  printf '创建买家失败\n' >&2; exit 1; }
printf '卖家 id=%s，买家 id=%s\n' "$seller" "$buyer"

product=$(post "$product_url/api/products" "{\"title\":\"消息链路测试 $suffix\",\"price\":10,\"category\":\"TEXTBOOK\",\"conditionLevel\":\"GOOD\",\"sellerId\":$seller}" | jq -er .id) || {
  printf '发布商品失败，请确认 product-service 已启动\n' >&2; exit 1; }
post "$product_url/api/products/$product/approve" '{}' >/dev/null
printf '商品 id=%s 已审核\n\n' "$product"

purchase=$(post "$purchase_url/api/purchases" "{\"productId\":$product,\"buyerId\":$buyer}") || {
  printf '购买失败，请确认 purchase-service 已启动\n' >&2; exit 1; }
check '购买返回 SOLD' 'SOLD' "$(printf '%s' "$purchase" | jq -r .status)"

# 轮询通知接口，最多等待 15 秒
found=""
for _ in $(seq 1 30); do
  body=$(curl -sS --max-time 5 "$notify_url/api/notifications/$buyer" 2>/dev/null || echo '[]')
  if printf '%s' "$body" | jq -e --argjson pid "$product" \
      'any(.[]; .productId == $pid and .type == "PURCHASE_COMPLETED")' >/dev/null 2>&1; then
    found="$body"
    break
  fi
  sleep 0.5
done
check '15 秒内消费到购买事件' 'yes' "$([ -n "$found" ] && echo yes || echo no)"
if [[ -n "$found" ]]; then
  printf '%s' "$found" | jq '.[0] | {type, productId, buyerId, sellerId, price, message}'
fi

# 通过 RabbitMQ 管理 API 确认队列与消费者
rabbit_user=$(sed -n 's/^RABBITMQ_USERNAME=//p' .env 2>/dev/null | tail -1)
rabbit_pass=$(sed -n 's/^RABBITMQ_PASSWORD=//p' .env 2>/dev/null | tail -1)
queue_json=$(curl -sS --max-time 8 -u "${rabbit_user:-guest}:${rabbit_pass:-guest}" \
  "$rabbit_api/api/queues/%2F/$queue_name" 2>/dev/null || echo '{}')
consumers=$(printf '%s' "$queue_json" | jq -r '.consumers // 0')
messages=$(printf '%s' "$queue_json" | jq -r '.messages // 0')
check '队列消费者数 >= 1' 'yes' "$([ "${consumers:-0}" -ge 1 ] && echo yes || echo no)"
printf '队列 %s: consumers=%s, messages=%s\n' "$queue_name" "$consumers" "$messages"

printf '\n== 结果: %d 通过, %d 失败 ==\n' "$pass" "$fail"
[[ "$fail" -eq 0 ]]
