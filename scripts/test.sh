#!/usr/bin/env bash
# 在本地独立测试，避免测试过程向真实 Nacos 注册服务。
set -eu
cd "$(dirname "$0")/.."
mvn org.apache.maven.plugins:maven-clean-plugin:3.5.0:clean test -Dspring.cloud.nacos.config.enabled=false -Dspring.cloud.nacos.discovery.enabled=false \
  -DargLine="-Dnet.bytebuddy.experimental=true" "$@"
