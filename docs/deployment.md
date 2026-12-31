# 商小淘本地部署

在仓库根目录执行命令。容器运行需要 Docker 和 Compose v2。本机编译与测试另需 JDK 25、Maven。验证脚本使用 Bash、curl、Python 3 和 jq。

## 首次配置

1. 按 [README 快速开始](../README.md#3-快速开始) 执行 `python3 scripts/init-env.py`。脚本从模板生成仅当前用户可读写的随机配置，不会覆盖已有文件。
2. 运行 `docker compose up -d --wait nacos`。按 README 初始化管理员，或在 [Nacos 控制台](http://127.0.0.1:18080) 设置与环境文件相同的口令。仅在新环境运行 `bash scripts/config-test.sh --init-only` 写入 dev 和 test 的课程配置。
3. 新数据库自动加载 [database](../database) 下的初始化脚本。旧版独立库升级时先启动 mysql-product 和 mysql-purchase，待健康后运行 `bash scripts/init-orders.sh` 补建订单与 Outbox 表。

## 启动与验证

```bash
docker compose up -d --build
docker compose ps
bash scripts/smoke-test.sh
```

服务就绪后打开[校园市场](http://127.0.0.1:18088/index.html)。业务端口见[架构说明](architecture.md)。执行 `bash scripts/e2e-test.sh --messages` 会新增测试用户、商品和订单。

## 启用监控

```bash
docker compose -f compose.yaml -f compose.monitoring.yaml up -d --build
bash scripts/monitoring-test.sh
```

查看 [Grafana](http://127.0.0.1:13000/d/shop)、[Prometheus](http://127.0.0.1:19090/targets) 和 [Zipkin](http://127.0.0.1:19411)。启动后等待六个采集目标上线再验证。

基础环境用 `docker compose stop` 停止。监控环境用 `docker compose -f compose.yaml -f compose.monitoring.yaml stop` 停止。两种方式均保留数据卷。
