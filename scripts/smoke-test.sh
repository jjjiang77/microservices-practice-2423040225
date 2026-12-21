#!/usr/bin/env bash
set -euo pipefail
# 默认检查 Nacos、网关与四个业务服务。
# HEALTH_URLS 可覆盖，格式为空格分隔的“名称=地址”。
check() {
  local label="$1" url="$2"
  if ! curl --fail --silent --show-error --location --connect-timeout 5 --max-time 15 "$url" > /dev/null; then
    printf 'FAIL: %s\n' "$label" >&2
    exit 1
  fi
  printf 'PASS: %s\n' "$label"
}

check_health() {
  local label="$1" url="$2" body
  if ! body=$(curl --fail --silent --show-error --connect-timeout 5 --max-time 15 "$url"); then
    printf 'FAIL: %s health unreachable (%s)\n' "$label" "$url" >&2
    exit 1
  fi
  if ! printf '%s' "$body" | python3 -c 'import json,sys; sys.exit(0 if json.load(sys.stdin).get("status") == "UP" else 1)'; then
    printf 'FAIL: %s health is not UP (%s)\n' "$label" "$url" >&2
    exit 1
  fi
  printf 'PASS: %s health UP (%s)\n' "$label" "$url"
}

check 'Nacos console' "${NACOS_CONSOLE_URL:-http://127.0.0.1:18080/}"

health_checks=${HEALTH_URLS:-"gateway=http://127.0.0.1:18088/actuator/health product=http://127.0.0.1:8082/actuator/health user=http://127.0.0.1:8081/actuator/health purchase=http://127.0.0.1:8083/actuator/health notification=http://127.0.0.1:8084/actuator/health"}
for entry in $health_checks; do
  check_health "${entry%%=*}" "${entry#*=}"
done

printf 'All configured checks passed. Business flow needs separate verification.\n'
