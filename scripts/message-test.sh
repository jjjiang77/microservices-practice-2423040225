#!/usr/bin/env bash
# Week11 异步消息链路测试：购买 → RabbitMQ → 通知消费者 → 查询通知。
# 用法：./scripts/message-test.sh
set -uo pipefail
cd "$(dirname "$0")/.."

rabbit_api=${RABBITMQ_API:-http://127.0.0.1:15672}
queue_name=shangxiaotao.purchase.notification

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

bash scripts/e2e-test.sh --messages || exit 1
echo "已收到下单、取消、成交通知"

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
