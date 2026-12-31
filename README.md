# 商小淘 · 校园二手交易平台

## 1. 项目介绍

校园里的教材、自行车和数码设备通常只有一件。两位同学同时下单，谁能拿到商品？面交取消后，商品怎样重新上架？商小淘把交易分为**下单预留、线下面交、确认收货**三个步骤，买卖双方都可以查看订单进度。系统不处理在线支付。

卖家注册登录后发布闲置，审核上架。买家可以按分类和标题找商品，下单后取消或确认收货。交易状态变化时，买家会收到站内通知。

![商小淘校园闲置市场](docs/images/screens/market.png)

| 技术 | 项目中的用途 |
|---|---|
| Java 25、Spring Boot 4.0.7、Maven | 五个独立服务的开发与聚合构建 |
| Spring Cloud Gateway、JWT | 统一访问入口和身份校验 |
| Nacos、OpenFeign、LoadBalancer | 注册发现、动态配置、按服务名调用和实例选择 |
| MySQL 8.4、Spring Data JPA、JDBC | 业务分库、行锁和本地事务 |
| RabbitMQ、Resilience4j | 异步通知和商品调用熔断 |
| Actuator、Micrometer、Prometheus、Grafana、Zipkin | 指标采集、仪表盘与调用链 |
| HTML、CSS、JavaScript | 网关托管的交易页面 |
| Docker Compose、GitHub Actions | 本地编排与自动构建验证 |

## 2. 架构设计

![系统总体架构](docs/images/architecture.png)

| 服务 | 本机 → 容器 | 职责 |
|---|---|---|
| gateway-service | 18088 → 8080 | 提供网页，验签并转发请求 |
| user-service | 8081 → 8081 | 管理账号、签发 JWT、查询信用分 |
| product-service | 8082 → 8082 | 发布、审核、预留与售出。第二实例仅在容器网络中访问 |
| purchase-service | 8083 → 8083 | 保存订单、处理状态迁移、补发事件 |
| notification-service | 8084 → 8084 | 消费交易事件，去重并保存通知 |

**为什么这样拆分？** 商品服务掌握一件闲置是否可售，购买服务记录交易过程。两个商品实例共享商品库，预留时对同一行加锁。买家需要立即知道预留结果，因此购买服务通过 Feign 同步调用商品服务。通知允许稍后到达，交给 RabbitMQ 异步处理。

![交易流程](docs/images/service-flow.png)

<details><summary>查看项目目录与构建范围</summary>

![项目结构](docs/images/project-structure.png)

```text
├── services/          网关、用户、商品、购买、通知
├── frontend/          网页和静态资源
├── database/          四个数据库的初始化脚本
├── monitoring/        采集配置与仪表盘
├── scripts/           初始化、测试与升级脚本
├── docs/              技术文档、图片与历次作业
├── .github/workflows/ 自动构建与临时部署
├── monolith/          早期单体版，不参与当前聚合构建
├── pom.xml            Maven 聚合入口
├── compose.yaml       基础服务
├── compose.monitoring.yaml
└── .env.example       配置模板
```
</details>

## 3. 快速开始

准备 Git、Docker 与 Compose v2、Bash、Python 3、curl 和 jq。镜像内使用 JDK 25 和 Maven 3.9，本机运行 Java 测试时才需另装 JDK 和 Maven。首次构建需要访问镜像仓库及 Maven Central。建议先关闭其他大型容器项目，为这一套环境预留约 8 GB Docker 内存。

### 首次安装

以下命令适用于全新目录和空数据卷。已有环境请保留原来的 `.env`，直接按下一节启动。

```bash
git clone https://github.com/jjjiang77/microservices-practice-2423040225.git
cd microservices-practice-2423040225
python3 scripts/init-env.py
docker compose config -q
docker compose up -d --wait nacos
curl -fsS -X POST http://127.0.0.1:8848/nacos/v3/auth/user/admin \
  --data-urlencode "password=$(sed -n 's/^NACOS_PASSWORD=//p' .env)" | jq -e '.code == 0'
bash scripts/config-test.sh --init-only
```

初始化脚本根据 [.env.example](.env.example) 生成随机值，遇到已有文件会停止。Nacos 管理员只初始化一次。`--init-only` 会向 dev 和 test 写入课程配置，已有自定义配置时请先查看[配置说明](docs/configuration.md)。

### 启动和访问

```bash
docker compose up -d --build
docker compose ps
bash scripts/smoke-test.sh
```

Java 服务启动和注册需要时间。如果检查过早失败，等待服务就绪后重试。打开[商小淘首页](http://127.0.0.1:18088/index.html)，选择「登录或注册」。可以用两个浏览器会话分别登录卖家和买家。

| 卖家发布 | 买家查看详情 |
|---|---|
| ![发布闲置](docs/images/screens/publish.png) | ![商品详情](docs/images/screens/detail.png) |
| **订单管理** | **交易消息** |
| ![订单管理](docs/images/screens/orders.png) | ![交易消息](docs/images/screens/inbox.png) |

## 4. API 文档

统一前缀为 `http://127.0.0.1:18088/api`。注册与登录允许匿名访问，其余交易接口在请求头中携带 `Authorization: Bearer <accessToken>`。

| 方法 | 路径 | 功能 | 身份 |
|---|---|---|---|
| POST | /users | 注册 | 匿名 |
| POST | /auth/login | 登录 | 匿名 |
| GET | /products、/products/{id} | 分页浏览、查看详情 | 已登录 |
| POST | /products | 发布闲置 | 卖家 |
| POST | /products/{id}/approve | 审核上架 | 商品所有者 |
| POST | /purchases | 创建订单 | 买家 |
| GET | /purchases、/purchases/{id} | 订单列表、详情 | 交易双方 |
| POST | /purchases/{id}/cancel | 取消预留 | 买家 |
| POST | /purchases/{id}/confirm | 确认收货 | 买家 |
| POST | /purchases/{id}/retry | 重试未完成的操作 | 买家 |
| GET | /notifications/{userId} | 查询站内通知 | 已登录 |

在 Bash 中注册一个新用户并登录。示例只输出用户编号和令牌类型。

```bash
API=http://127.0.0.1:18088/api
ID="S$(date +%s)"
CREDENTIALS=$(jq -cn --arg id "$ID" '{studentId:$id,password:("Campus-"+$id)}')
curl -fsS "$API/users" -H 'Content-Type: application/json' \
  -d "$(jq '.+{nickname:"小禾"}' <<<"$CREDENTIALS")" | jq '{id,nickname}'
LOGIN=$(curl -fsS "$API/auth/login" -H 'Content-Type: application/json' -d "$CREDENTIALS")
TOKEN=$(jq -er .accessToken <<<"$LOGIN")
jq '{userId,tokenType}' <<<"$LOGIN"
curl -fsS "$API/products?status=ON_SALE" -H "Authorization: Bearer $TOKEN" | jq '.content[] | {id,title}'
```

从查询结果中选择另一位用户的在售商品，替换示例编号。下单会实际预留该商品。

```bash
PRODUCT_ID=42
curl -fsS "$API/purchases" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d "{\"productId\":$PRODUCT_ID}" | jq '{id,productId,status}'
```

下单响应示例（仅展示所选字段，编号以实际返回为准）

```json
{"id":101,"productId":42,"status":"PENDING_HANDOVER"}
```

订单冲突返回 409。遇到 503，先查订单列表，已有中间状态订单时使用原订单重试。详见[交易 API](docs/api.md)。

## 5. 部署说明

各服务的 Dockerfile 使用 Maven 构建可执行 JAR，再复制到 Java 25 运行镜像。Compose 管理 Nacos、RabbitMQ、四个 MySQL 实例和应用容器。新数据卷首次启动时执行 [database](database) 中的脚本。旧版独立库升级见[部署说明](docs/deployment.md)。

| 本机端口 | 容器端口 | 用途 |
|---|---|---|
| 18080、8848、9848 | 8080、8848、9848 | [Nacos 控制台](http://127.0.0.1:18080)、API 与 gRPC |
| 13306、13307、13308、13309 | 各 3306 | 用户、商品、订单、通知库 |
| 15672 | 15672 | [RabbitMQ 管理](http://127.0.0.1:15672)，消息端口 5672 仅限容器内部 |
| 19090、13000、19411 | 9090、3000、9411 | [Prometheus](http://127.0.0.1:19090/targets)、[Grafana](http://127.0.0.1:13000/d/shop)、[Zipkin](http://127.0.0.1:19411) |

应用端口见第 2 节。数据库、RabbitMQ、Nacos 的凭据和 JWT 密钥保存在本地 `.env` 中。购买开关、价格上限、分页大小等业务参数由 Nacos 下发。不要把本地配置提交到 Git。

### 启用监控

```bash
docker compose -f compose.yaml -f compose.monitoring.yaml up -d --build
bash scripts/monitoring-test.sh
```

先访问交易页面产生请求，等待至少两个采集周期。若仪表盘缺少实例，先检查 Prometheus 的六个采集目标。若网关返回 503，检查 Nacos 注册列表和 `docker compose logs --tail=80 purchase-service product-service`。

基础环境用 `docker compose stop` 停止，`docker compose start` 恢复。监控模式在这两条命令的 `compose` 后加 `-f compose.yaml -f compose.monitoring.yaml`。停止会保留数据卷。

## 6. 项目亮点

| 遇到的问题 | 实现与验证方式 |
|---|---|
| 两个实例同时预留同一商品 | 商品库行锁保护状态迁移，订单库限制同一商品的活动订单。重复购买应返回 409 |
| 商品更新后调用超时 | 保留订单中间状态，按原订单号重试。Resilience4j 在商品调用连续失败时快速返回 503 |
| 订单已提交但消息代理暂不可用 | 订单状态与 Outbox 同事务写入。收到确认且无退回才删除待发记录，通知库用 eventId 唯一键去重 |
| 请求经过多个实例，难以定位耗时 | 用 Grafana 比较实例流量，用 Zipkin 查看同步调用链。后台投递另按订单号和事件编号关联 |

![监控与持续集成](docs/images/observability.png)

| Grafana 实例指标 | Zipkin 调用链 |
|---|---|
| ![运行指标](docs/images/screens/grafana.png) | ![调用链](docs/images/screens/zipkin.png) |

### 测试与持续集成

```bash
bash scripts/test.sh
bash scripts/smoke-test.sh
bash scripts/e2e-test.sh --messages
```

本地 15 项 Maven 测试通过。端到端测试会写入测试账号、商品和订单。故障与配置刷新实验请在独立环境进行。[GitHub Actions](.github/workflows/verify.yml) 执行 Maven 测试、保存报告并构建五个镜像。推送到 main 后还在临时运行器部署，验证健康状态与交易通知，结束后释放环境。

[验收记录](docs/testing.md) · [架构](docs/architecture.md) · [服务通信](docs/service-communication.md) · [分库](docs/database.md) · [鉴权](docs/security.md) · [异步消息](docs/messaging.md) · [配置](docs/configuration.md) · [部署](docs/deployment.md) · [接口](docs/api.md)

<details><summary>第 1 至 12 周课程实践记录</summary>


| 周次 | 个人项目实践 | 提交材料 |
|---|---|---|
| Week 01 | 开发环境与个人仓库 | [已提交 · 查看记录](docs/homework/week-01/index.md) |
| Week 02 | 校园二手交易选题与功能设计 | [已提交 · 查看记录](docs/homework/week-02/index.md) |
| Week 03 | Spring Boot 工程创建与测试 | [已提交 · 查看记录](docs/homework/week-03/index.md) |
| Week 04 | REST API 与 MySQL 持久化 | [已提交 · 查看记录](docs/homework/week-04/index.md) |
| Week 05 | Docker 镜像与 Compose 编排 | [已提交 · 查看记录](docs/homework/week-05/index.md) |
| Week 06 | 单体拆分与服务独立部署 | [已提交 · 查看记录](docs/homework/week-06/index.md) |
| Week 07 | Nacos 服务注册与发现 | [已提交 · 查看记录](docs/homework/week-07/index.md) |
| Week 08 | OpenFeign、负载均衡与故障恢复 | [已提交 · 查看记录](docs/homework/week-08/index.md) |
| Week 09 | API 网关、JWT 与角色权限 | [已提交 · 查看记录](docs/homework/week-09/index.md) |
| Week 10 | Nacos 配置中心与动态刷新 | [已提交 · 查看记录](docs/homework/week-10/index.md) |
| Week 11 | RabbitMQ 异步成交通知 | [已提交 · 查看记录](docs/homework/week-11/index.md) |
| Week 12 | 商品服务双实例扩容与数据一致性 | [已提交 · 查看记录](docs/homework/week-12/index.md) |

</details>
