#!/bin/zsh
set -e
cd "${0:A:h}"
export PATH="/Applications/Docker.app/Contents/Resources/bin:/opt/homebrew/bin:/usr/local/bin:$PATH"
python3 scripts/source-map.py || echo "源码定位暂不可用，仍可浏览市场。"
echo "正在启动 Docker Desktop…"
docker info >/dev/null 2>&1 || open -a Docker
for i in {1..90}; do
  docker info >/dev/null 2>&1 && break
  sleep 2
done
docker compose up -d
echo "等待服务启动和注册…"
for i in {1..90}; do
  ready=yes
  for port in 18088 8081 8082 8083 8084; do
    curl -fsS --max-time 3 "http://127.0.0.1:$port/actuator/health" >/dev/null 2>&1 || ready=no
  done
  if [[ $ready == yes ]] && curl -fsS http://127.0.0.1:18088/index.html >/dev/null; then
    sleep 5
    open http://127.0.0.1:18088/index.html
    exit 0
  fi
  sleep 2
done
echo "服务未全部就绪，请在 Docker Desktop 检查容器日志。"
exit 1
