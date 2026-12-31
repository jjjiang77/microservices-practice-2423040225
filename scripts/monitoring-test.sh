#!/usr/bin/env bash
set -euo pipefail
curl -fsS http://127.0.0.1:13000/api/dashboards/uid/shop | jq -e '.dashboard.panels | length >= 6'
curl -fsSG http://127.0.0.1:19090/api/v1/query --data-urlencode 'query=up{job="shop"}' |
  jq -e '.data.result | length == 6 and all(.[]; .value[1] == "1")'
curl -sS -H "Content-Type: application/json" -d "{}" http://127.0.0.1:18088/api/auth/login >/dev/null
for i in {1..20}; do
  if curl -fsS 'http://127.0.0.1:19411/api/v2/traces?serviceName=gateway-service&limit=100&lookback=60000' |
    jq -e 'any(.[]; [.[].localEndpoint.serviceName] | contains(["gateway-service","user-service"]))'; then
    echo 'Grafana 面板、六个采集目标和网关到用户的调用链均正常'
    exit 0
  fi
  sleep 2
done
echo '未找到网关到用户服务的跨服务调用链' >&2
exit 1
