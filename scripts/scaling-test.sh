#!/usr/bin/env bash
# Week12 商品服务扩容验证：单实例基线 → 双实例 → 停止原实例 → 恢复并缩容。
# 所有业务读写均通过 gateway-service；不清空已有业务数据，不在输出中打印 Token 或密码。
set -uo pipefail
cd "$(dirname "$0")/.."

gateway_url=${GATEWAY_URL:-http://127.0.0.1:8080}
compose=(docker compose)
suffix="SC$(date +%s)$RANDOM"
body=$(mktemp)
token=""
pass=0
fail=0

cleanup() {
  rm -f "$body"
  # 无论成功或失败，都尽量恢复原实例并缩容到单实例。
  "${compose[@]}" start product-service >/dev/null 2>&1 || true
  "${compose[@]}" stop product-service-replica >/dev/null 2>&1 || true
}
trap cleanup EXIT

check() {
  local name=$1 expected=$2 actual=$3
  if [[ "$expected" == "$actual" ]]; then
    pass=$((pass + 1))
    printf 'PASS  %-44s 期望 %-4s 实际 %s\n' "$name" "$expected" "$actual"
  else
    fail=$((fail + 1))
    printf 'FAIL  %-44s 期望 %-4s 实际 %s\n' "$name" "$expected" "$actual"
    printf '      最近响应: %s\n' "$(tr -d '\n' <"$body" | cut -c1-220)"
  fi
}

fatal() {
  printf 'FATAL %s\n' "$1" >&2
  exit 1
}

# request METHOD PATH [JSON]：状态码写入 status，响应体写入 $body；不输出鉴权头。
request() {
  local method=$1 path=$2 data=${3:-}
  : >"$body"
  local args=(-sS --max-time 15 -o "$body" -w '%{http_code}' -X "$method")
  if [[ -n "$token" ]]; then
    args+=(-H "Authorization: Bearer $token")
  fi
  if [[ -n "$data" ]]; then
    args+=(-H 'Content-Type: application/json' -d "$data")
  fi
  status=$(curl "${args[@]}" "$gateway_url$path" 2>/dev/null || true)
}

product_matches() {
  local id=$1 title=$2 price=$3
  jq -e --argjson id "$id" --arg title "$title" --arg price "$price" --argjson seller "$seller_id" \
    '.id == $id and .title == $title and .sellerId == $seller and (.price | tonumber) == ($price | tonumber)' \
    "$body" >/dev/null 2>&1
}

wait_product() {
  local id=$1 title=$2 price=$3 limit=${4:-90}
  local elapsed=0 consecutive=0
  while (( elapsed < limit )); do
    request GET "/api/products/$id"
    if [[ "$status" == 200 ]] && product_matches "$id" "$title" "$price"; then
      consecutive=$((consecutive + 1))
      # 连续成功三次，避免旧实例尚未从网关列表剔除时把偶然成功当成就绪。
      (( consecutive >= 3 )) && return 0
    else
      consecutive=0
    fi
    sleep 2
    elapsed=$((elapsed + 2))
  done
  return 1
}

create_product() {
  local title=$1 price=$2
  request POST /api/products "{\"title\":\"$title\",\"description\":\"Week12 扩容验证 $suffix\",\"price\":$price,\"category\":\"TEXTBOOK\",\"conditionLevel\":\"GOOD\",\"sellerId\":$seller_id}"
  [[ "$status" == 201 ]] || return 1
  created_id=$(jq -er '.id' "$body" 2>/dev/null) || return 1
  product_matches "$created_id" "$title" "$price"
}

create_product_when_ready() {
  local title=$1 price=$2 limit=${3:-90}
  local elapsed=0
  while (( elapsed < limit )); do
    if create_product "$title" "$price"; then
      return 0
    fi
    printf '等待剩余实例可写：HTTP %s，%s 秒后重试\n' "$status" "$((elapsed + 2))"
    # 业务校验错误不重试；仅连接失败或网关/服务暂不可用时等待发现刷新。
    case "$status" in
      000|500|502|503|504) ;;
      *) return 1 ;;
    esac
    sleep 2
    elapsed=$((elapsed + 2))
  done
  return 1
}

log_reads() {
  local service=$1 id=$2
  # Tomcat 访问日志写入容器文件；商品 ID 每次唯一，因此不会把历史请求计入本次验证。
  "${compose[@]}" exec -T "$service" sh -c \
    "grep -h 'GET /api/products/$id HTTP' /tmp/product-tomcat/logs/access_log.* 2>/dev/null | wc -l" \
    2>/dev/null | tr -d ' '
}

command -v jq >/dev/null 2>&1 || fatal '缺少 jq'
printf '== Week12 product-service 扩容验证 ==\n网关: %s\n实验标识: %s\n\n' "$gateway_url" "$suffix"

# 0. 等待网关就绪，准备单实例基线。
ready=no
for _ in $(seq 1 45); do
  request GET /actuator/health
  if [[ "$status" == 200 ]]; then ready=yes; break; fi
  sleep 2
done
check '网关健康检查就绪' yes "$ready"
[[ "$ready" == yes ]] || fatal '网关未就绪'
"${compose[@]}" up -d product-service >/dev/null || fatal '无法启动原实例'
"${compose[@]}" stop product-service-replica >/dev/null 2>&1 || true

# 通过网关注册本次专用卖家并登录，后续商品请求携带该用户 Token。
request POST /api/users "{\"studentId\":\"$suffix\",\"nickname\":\"扩容验证卖家\",\"password\":\"ScalePass123\"}"
[[ "$status" == 201 || "$status" == 200 ]] || fatal "创建卖家失败 HTTP $status"
seller_id=$(jq -er '.id' "$body") || fatal '卖家响应缺少 id'
request POST /api/auth/login "{\"studentId\":\"$suffix\",\"password\":\"ScalePass123\"}"
[[ "$status" == 200 ]] || fatal "登录失败 HTTP $status"
token=$(jq -er '.accessToken' "$body") || fatal '登录响应缺少 accessToken'
printf '卖家 ID: %s（Token 已获取但不打印）\n\n' "$seller_id"

# 1. 单实例基线：记录原容器 ID，创建并读回第一条商品。
original_container=$("${compose[@]}" ps -q product-service)
[[ -n "$original_container" ]] || fatal '找不到原 product-service 容器'
printf '[阶段1] 单实例基线，原容器 ID=%s\n' "${original_container:0:12}"
first_title="Week12-基线-$suffix"
first_price=88.88
create_product "$first_title" "$first_price" || fatal "创建基线商品失败 HTTP $status: $(tr -d '\n' <"$body")"
first_id=$created_id
request GET "/api/products/$first_id"
check '单实例创建并读回原记录' yes "$([[ "$status" == 200 ]] && product_matches "$first_id" "$first_title" "$first_price" && echo yes || echo no)"
printf '原记录: '
jq -c '{id,title,price,status,sellerId}' "$body"

# 2. 启动 Compose 中的第二实例，重复经网关读取同一记录。
printf '\n[阶段2] 启动 product-service-replica，形成双实例\n'
stage2_since=$(date -u '+%Y-%m-%dT%H:%M:%S.000000000Z')
"${compose[@]}" up -d --no-deps product-service-replica >/dev/null || fatal '无法启动第二实例'
replica_started=no
for _ in $(seq 1 45); do
  if "${compose[@]}" logs --since "$stage2_since" product-service-replica 2>/dev/null | grep -q 'Started .*Application'; then
    replica_started=yes
    break
  fi
  sleep 2
done
check '第二实例完成启动并注册' yes "$replica_started"
if wait_product "$first_id" "$first_title" "$first_price" 90; then
  check '双实例阶段读取扩容前记录' yes yes
else
  check '双实例阶段读取扩容前记录' yes no
fi
"${compose[@]}" ps product-service product-service-replica
# 网关发现列表有刷新间隔；限时分批查询，直到两个实例的访问日志都出现本次商品 ID。
batch=0
while (( batch < 9 )); do
  batch=$((batch + 1))
  for _ in $(seq 1 24); do
    request GET "/api/products/$first_id"
    [[ "$status" == 200 ]] && product_matches "$first_id" "$first_title" "$first_price" || fatal '双实例重复查询出现错误响应'
  done
  original_reads=$(log_reads product-service "$first_id")
  replica_reads=$(log_reads product-service-replica "$first_id")
  printf '第 %d 批网关查询后访问日志：原实例=%s 次，第二实例=%s 次\n' "$batch" "$original_reads" "$replica_reads"
  (( original_reads > 0 && replica_reads > 0 )) && break
  sleep 10
done
check '访问日志证明原实例处理请求' yes "$([[ ${original_reads:-0} -gt 0 ]] && echo yes || echo no)"
check '访问日志证明第二实例处理请求' yes "$([[ ${replica_reads:-0} -gt 0 ]] && echo yes || echo no)"

# 3. 停止扩容前的原容器，等待发现刷新后验证原记录可读、新记录可写。
printf '\n[阶段3] 停止原容器 %s，仅保留第二实例\n' "${original_container:0:12}"
"${compose[@]}" stop product-service >/dev/null || fatal '无法停止原实例'
if wait_product "$first_id" "$first_title" "$first_price" 90; then
  check '停止原实例后读取扩容前记录' yes yes
  printf '剩余实例返回: '
  jq -c '{id,title,price,status,sellerId}' "$body"
else
  check '停止原实例后读取扩容前记录' yes no
fi
second_title="Week12-剩余实例-$suffix"
second_price=66.66
if create_product_when_ready "$second_title" "$second_price" 90; then
  second_id=$created_id
  check '停止原实例后创建新记录' yes yes
else
  second_id=0
  check '停止原实例后创建新记录' yes no
fi
if [[ "$second_id" != 0 ]] && wait_product "$second_id" "$second_title" "$second_price" 60; then
  check '停止原实例后读回新记录' yes yes
  printf '新记录: '
  jq -c '{id,title,price,status,sellerId}' "$body"
else
  check '停止原实例后读回新记录' yes no
fi
replica_new_reads=0
for _ in $(seq 1 15); do
  replica_new_reads=$(log_reads product-service-replica "$second_id")
  (( ${replica_new_reads:-0} > 0 )) && break
  sleep 2
done
printf '第二实例新记录访问日志=%s 次\n' "${replica_new_reads:-0}"
check '第二实例日志确认后续读写' yes "$([[ ${replica_new_reads:-0} -gt 0 ]] && echo yes || echo no)"

# 4. 恢复原实例并等待其健康，再停止第二实例；核对两条记录仍存在。
printf '\n[阶段4] 恢复原实例，随后缩容到单实例\n'
"${compose[@]}" start product-service >/dev/null || fatal '无法恢复原实例'
original_health=no
for _ in $(seq 1 45); do
  code=$(curl -sS --max-time 5 -o /dev/null -w '%{http_code}' http://127.0.0.1:18081/actuator/health 2>/dev/null || true)
  if [[ "$code" == 200 ]]; then original_health=yes; break; fi
  sleep 2
done
check '原实例恢复并健康' yes "$original_health"
"${compose[@]}" stop product-service-replica >/dev/null || fatal '无法缩容第二实例'
if wait_product "$first_id" "$first_title" "$first_price" 90; then
  check '缩容后第一条记录保持一致' yes yes
  printf '第一条最终响应: '
  jq -c '{id,title,price,status,sellerId}' "$body"
else
  check '缩容后第一条记录保持一致' yes no
fi
if [[ "$second_id" != 0 ]] && wait_product "$second_id" "$second_title" "$second_price" 60; then
  check '缩容后第二条记录保持一致' yes yes
  printf '第二条最终响应: '
  jq -c '{id,title,price,status,sellerId}' "$body"
else
  check '缩容后第二条记录保持一致' yes no
fi
"${compose[@]}" ps product-service product-service-replica

printf '\n== 结果: %d 通过, %d 失败；商品ID=%s,%s；原容器ID=%s ==\n' \
  "$pass" "$fail" "$first_id" "$second_id" "${original_container:0:12}"
[[ "$fail" -eq 0 ]]
