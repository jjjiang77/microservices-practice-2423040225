# 商小淘 · 校园二手交易平台

## 1. 项目介绍

### 1.1 项目背景和目标

商小淘是基于《微服务开发与实践》课程开发的校园二手交易平台。项目从同学们转让教材、数码设备和生活用品的场景出发，把分散在聊天群里的商品信息、购买意向和交接进度集中到一个平台上。

**业务目标**是让卖家能够发布和管理闲置物品，让买家能够查找商品、下单预留，并在校内面交后确认收货。双方可以查询交易记录，平台不处理在线支付。

**课程目标**是将早期单体应用逐步拆分为可独立部署的服务，用一笔真实交易验证服务发现、跨服务调用、数据一致性、异步通知和故障恢复。

### 1.2 功能描述

| 功能分类 | 使用者 | 主要操作 |
|---|---|---|
| 账号管理 | 全体用户 | 注册、登录、退出登录，查看个人发布记录 |
| 商品管理 | 卖家 | 填写商品信息、审核上架、查看商品状态 |
| 市场浏览 | 买家 | 按分类筛选、按标题搜索、查看价格与卖家信息 |
| 订单管理 | 买卖双方 | 分别查看买入和卖出订单，跟踪待面交、已取消和已完成状态 |
| 面交处理 | 买家 | 预留商品、取消订单、验货后确认收货 |
| 站内消息 | 买家 | 接收预留、取消及成交通知 |

![商小淘校园闲置市场](docs/images/screens/market.png)

### 1.3 技术栈列表

| 用途 | 技术 | 在商小淘中的应用 |
|---|---|---|
| 前端 | 🌐 HTML · 🎨 CSS · ⚡ JavaScript | 市场首页、发布表单、订单与消息页面 |
| 后端 | ☕ Java 25 · 🍃 Spring Boot 4.0.7 · 📦 Maven | 独立构建网关与四个业务服务 |
| 统一入口 | 🚪 Spring Cloud Gateway · 🔑 JWT | 路由、校验登录身份、转发用户信息 |
| 服务治理 | 🧭 Nacos · 🔗 OpenFeign · ⚖️ LoadBalancer | 注册发现、配置刷新、跨服务调用和实例选择 |
| 数据存储 | 🐬 MySQL 8.4 · 🗃️ Spring Data JPA · 🧩 JDBC | 分库管理、商品行锁、订单本地事务 |
| 消息与容错 | 🐇 RabbitMQ · 🛡️ Resilience4j | 传递交易事件、限制故障期间的远程调用 |
| 指标监控 | 🩺 Actuator · 📏 Micrometer · 🔥 Prometheus · 📊 Grafana | 暴露指标、定时采集、查看实例流量和延迟 |
| 链路追踪 | 🔍 Micrometer Tracing · 🧵 Zipkin | 关联同一次请求经过的服务与耗时 |
| 部署与测试 | 🐳 Docker Compose · ⚙️ GitHub Actions | 编排本地环境、自动测试、构建镜像与临时部署 |

## 2. 架构设计

### 2.1 系统架构图

浏览器统一访问网关。蓝色箭头表示同步调用，绿色虚线表示异步消息。图底部展示可选监控环境中指标采集和链路追踪的方向。

![商小淘总体架构，含双实例、订单 Outbox、指标监控和链路追踪](docs/images/architecture.png)

### 2.2 服务说明

#### 服务职责与数据边界

| 服务 | 容器端口 | 负责的操作 | 数据与依赖 |
|---|---:|---|---|
| 网关 `gateway-service` | 8080 | 提供前端页面，按路径匹配路由，校验 JWT，过滤客户端传入的身份头 | 不保存业务数据，通过 Nacos 发现服务实例 |
| 用户 `user-service` | 8081 | 注册账号、校验密码、签发令牌，向商品服务提供用户和信用信息 | 用户库保存账号、密码哈希、角色和信用分 |
| 商品 `product-service` | 8082 | 发布、审核、查询商品，校验购买资格，执行预留、释放和售出 | A、B 两个实例共享商品库，通过 Feign 查询用户 |
| 购买 `purchase-service` | 8083 | 保存商品快照，创建、取消和确认订单，处理未完成操作的重试 | 订单库保存订单及待发事件，同步调用商品服务，异步投递至 RabbitMQ |
| 通知 `notification-service` | 8084 | 消费预留、取消和成交事件，生成可查询的站内消息 | 通知库按 `eventId` 去重，避免重复展示 |

#### 从期中到期末的端口调整

下表沿用期末汇报的端口变迁表，箭头左侧是**本机访问端口**，右侧是**容器监听端口**。

| 版本 | 网关入口 | 用户 | 商品 A | 购买 | 通知 |
|---|---|---|---|---|---|
| 期中 | 8080 → 8080 | 8081 → 8081 | 18081 → 8080 | 8083 → 8083 | 8084 → 8084 |
| 期末 | **18088 → 8080** | 8081 → 8081 | **8082 → 8082** | 8083 → 8083 | 8084 → 8084 |

期中调试商品服务时，浏览器用 18081，容器日志显示 8080，排查问题需要来回核对映射。期末将业务服务按 8081–8084 连续编号，本机调试端口与容器端口一一对应。网关保留容器端口 8080，单独用 **18088** 作为网页和 API 的统一入口。

**商品副本为什么不用 8085？** 两个容器拥有不同的网络地址，都能监听 8082。只有实例 A 映射到本机，实例 B 只在容器网络中提供服务。网关按 `lb://product-service` 选择实例，浏览器无需知道请求由哪个副本处理。

### 2.3 技术选型理由

#### 服务间调用为什么选 OpenFeign？

购买服务需要反复调用商品服务的两个接口，分别用于读取商品快照和变更商品状态。使用 RestTemplate 也可以配合负载均衡，但项目需要自行封装请求地址、请求头和响应类型。

在 [ProductClient](services/purchase-service/src/main/java/com/zjgsu/jby/client/ProductClient.java) 中，OpenFeign 将这些约定集中写在 Java 接口上。调用方使用 `get` 和 `purchase` 两个方法，Nacos 提供可用实例，LoadBalancer 负责选择实例。商品服务从一个实例扩展到两个时，购买逻辑无需修改。

#### 其他核心技术如何配合？

| 设计问题 | 技术选择 | 选择依据 |
|---|---|---|
| 谁来校验登录身份？ | Gateway + JWT | 入口统一验签，业务服务再判断当前用户能否操作具体商品或订单，避免每个服务重复解析令牌 |
| 实例和配置变化后怎么更新？ | Nacos | 实例地址由服务注册维护。分页大小、价格上限和购买开关可独立调整，无需为一次参数变化重建镜像 |
| 两个买家同时下单怎么办？ | MySQL 行锁与唯一约束 | 两个副本都能访问同一商品行，数据库可以在同一处协调并发写入。单个 JVM 内的锁无法覆盖另一个容器 |
| 哪些操作必须同步完成？ | Feign + RabbitMQ | 买家需要立即知道预留结果，站内消息允许稍后到达。通知服务暂时离线时，交易仍可继续 |
| 商品服务持续失败怎么办？ | Resilience4j | 超时限制单次等待，熔断减少故障期间重复调用。涉及写入时保留订单状态，避免把未知结果当成成功 |
| 如何区分整体变慢和单次请求变慢？ | Prometheus + Grafana + Zipkin | 指标用于比较实例和时间段，追踪用于定位某一笔请求中耗时较长的调用 |

#### 一笔购买经过哪些服务？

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

### 3.1 环境要求

| 你要做什么 | 需要准备 | 用途 |
|---|---|---|
| 获取并运行项目 | Git、Docker、Docker Compose v2 | 克隆仓库，构建镜像并启动容器 |
| 执行下方初始化和检查命令 | Bash、Python 3、curl、jq | 生成配置、写入 Nacos、检查接口响应 |
| 在本机编译或运行 Java 测试 | JDK 25、Maven 3.9 | 仅本机开发需要。Docker 构建镜像已包含这两项 |

**首次构建**需要连接镜像仓库和 Maven Central。以下步骤使用 Bash，适用于 macOS、Linux 或 Windows 的 WSL 环境。

**资源建议**：本项目在约 8 GB Docker 内存下单套运行通过。两套完整环境同时运行时曾触发内存不足，建议一次运行一套。

### 3.2 安装步骤

#### 第一步　获取源码

```bash
git clone https://github.com/jjjiang77/microservices-practice-2423040225.git
cd microservices-practice-2423040225
```

#### 第二步　生成本机配置

首次安装执行以下命令。已有 `.env` 和数据卷时，保留原凭据，直接转到 3.3。

```bash
python3 scripts/init-env.py
docker compose config -q
```

脚本读取 [.env.example](.env.example) 并生成随机凭据，不会覆盖现有文件。配置校验成功时没有输出。

#### 第三步　初始化 Nacos

以下命令仅用于全新环境。管理员密码只初始化一次，`--init-only` 会向 dev 和 test 写入课程配置。

```bash
docker compose up -d --wait nacos
curl -fsS -X POST http://127.0.0.1:8848/nacos/v3/auth/user/admin \
  --data-urlencode "password=$(sed -n 's/^NACOS_PASSWORD=//p' .env)" | jq -e '.code == 0'
bash scripts/config-test.sh --init-only
```

### 3.3 启动和访问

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

### 4.1 接口列表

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

### 4.2 请求示例

在 Bash 中注册新用户并登录，再用返回的令牌查询在售商品。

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

### 4.3 响应示例

以下是下单成功后选取的三个字段，编号以实际返回为准。

```json
{"id":101,"productId":42,"status":"PENDING_HANDOVER"}
```

订单冲突返回 409。遇到 503，先查订单列表，已有中间状态订单时使用原订单重试。详见[交易 API](docs/api.md)。

## 5. 部署说明

### 5.1 Docker 分步部署

第 3 节适合第一次运行。需要逐层检查启动过程时，完成 3.2 后按下面的顺序操作。所有命令均在仓库根目录执行。

#### 第一步　构建五个服务镜像

```bash
docker compose build gateway-service user-service product-service purchase-service notification-service
```

每个 Dockerfile 先在 Maven 镜像中编译源码，再将 JAR 复制到 Java 25 运行镜像。商品 A、B 共用同一个镜像，扩容无需重新编译。

#### 第二步　启动基础组件和数据库

```bash
docker compose up -d --wait nacos rabbitmq mysql-user mysql-product mysql-purchase mysql-notification
docker compose ps
```

确认六个基础容器均为 `healthy`。MySQL 仅在空数据卷首次启动时执行 [database](database) 下的初始化脚本。已有独立库需要补建订单或 Outbox 表时，先查看[数据库升级步骤](docs/deployment.md)，不要删除原数据卷。

#### 第三步　启动业务服务和网关

```bash
docker compose up -d --no-build
docker compose ps
bash scripts/smoke-test.sh
```

基础环境共 12 个容器。检查网关与四个业务服务的健康状态，再访问 [Nacos 控制台](http://127.0.0.1:18080)，确认 `PERSONAL_GROUP` 中的 `product-service` 有两个健康实例。

#### 第四步　按需启用监控和追踪

```bash
docker compose -f compose.yaml -f compose.monitoring.yaml up -d --build
bash scripts/monitoring-test.sh
```

监控模式增加 Prometheus、Grafana 和 Zipkin，共 15 个容器。打开商品详情或提交一笔订单后，等待至少两个采集周期，再查看实例流量与请求耗时。

### 5.2 配置说明

| 使用者 | 需要关注的配置 | 何时修改 |
|---|---|---|
| 普通体验者 | [市场首页](http://127.0.0.1:18088/index.html) 的注册与登录 | 已部署时直接使用网页，无需配置数据库或中间件 |
| 首次部署者 | `.env` 中的 `MYSQL_ROOT_PASSWORD`、`MYSQL_PASSWORD`、`RABBITMQ_PASSWORD`、`NACOS_PASSWORD` | 首次由脚本生成。复用数据卷时须与已有账号保持一致 |
| 后端开发者 | `JWT_SECRET`、`GATEWAY_INTERNAL_SECRET`、各服务的 `application.yml` | 修改鉴权或联调服务时核对。用户服务与网关共用 JWT 密钥，网关与下游约定内部密钥 |
| 业务配置维护者 | Nacos 中的 `dev` / `test` 命名空间和 `SHANGXIAOTAO_GROUP` 配置组 | 调整价格上限、信用门槛、分页大小和购买开关。修改前确认目标环境 |
| 测试与运维人员 | [监控扩展](compose.monitoring.yaml)、[采集目标](monitoring/prometheus.yml) | 排查错误、观察扩容或追踪慢请求时启用。监控模式全量采样，基础模式默认采样率为零 |

敏感凭据只放在本地 `.env`，不要提交到 Git。服务发现使用的 `PERSONAL_GROUP` 与配置中心的 `SHANGXIAOTAO_GROUP` 用途不同，详见[配置说明](docs/configuration.md)。

### 5.3 端口说明

浏览器统一访问 **18088**，四个业务服务的本机调试端口为 **8081–8084**。其余组件按下表访问。

| 本机端口 | 容器端口 | 用途 |
|---|---|---|
| 18080、8848、9848 | 8080、8848、9848 | [Nacos 控制台](http://127.0.0.1:18080)、API 与 gRPC |
| 13306、13307、13308、13309 | 各 3306 | 用户、商品、订单、通知库 |
| 15672 | 15672 | [RabbitMQ 管理](http://127.0.0.1:15672)，消息端口 5672 仅限容器内部 |
| 19090、13000、19411 | 9090、3000、9411 | [Prometheus](http://127.0.0.1:19090/targets)、[Grafana](http://127.0.0.1:13000/d/shop)、[Zipkin](http://127.0.0.1:19411) |

### 5.4 停止、恢复与排查

| 环境 | 保留数据并停止 | 恢复已有容器 |
|---|---|---|
| 基础 | `docker compose stop` | `docker compose start` |
| 含监控 | `docker compose -f compose.yaml -f compose.monitoring.yaml stop` | `docker compose -f compose.yaml -f compose.monitoring.yaml start` |

- **网关刚启动时返回 503**。先检查 Nacos 中的服务注册状态。网关健康检查通过时，业务实例可能尚未注册完成。
- **订单停留在处理中**。执行 `docker compose logs --tail=80 purchase-service product-service`，核对商品服务是否恢复，再从原订单重试。
- **仪表盘缺少实例**。打开 [Prometheus 采集目标](http://127.0.0.1:19090/targets)，检查六个目标的状态和最近一次采集错误。

## 6. 项目亮点

### 6.1 特色功能：把下单和面交分开

买家下单后，商品进入 `RESERVED`，订单进入 `PENDING_HANDOVER`。此时双方可以约定地点，其他买家无法重复预留。买家验货后确认收货，商品才变为 `SOLD`。如果面交取消，原订单保留为 `CANCELLED`，商品重新上架，卖家无需重新发布。

### 6.2 技术难点与解决方案

#### 一件商品，两个实例，如何避免重复出售？

商品实例 A 和 B 都能接收购买请求。每次预留前，商品服务先锁定数据库中的商品行，再检查当前状态。订单库同时限制每件商品只能有一笔进行中的订单。

**实测**：连续 8 次查询由两个实例各处理 4 次，重复下单返回 409。停掉一个副本后，切换期间出现过一次 500，稳定后单实例完成了订单 19 并发送通知。

#### 请求超时后，如何知道该不该重新下单？

商品库可能已经完成更新，但响应没有送达购买服务。购买服务先保存订单及操作方向，超时后保留中间状态。买家重试同一订单时，商品服务根据订单号和目标状态识别重复请求。Resilience4j 在持续失败时暂时拦截远程调用，减少无效等待。

**实测**：两个商品实例都停机时，下单返回 503，商品记录未发生变化。恢复后，原订单可以继续处理，后续购买也能正常成交。

#### 订单已成交，消息队列却停了怎么办？

购买服务把订单状态和待发事件写入同一个本地事务。后台任务按序投递，只有 RabbitMQ 确认接收且消息没有退回时，才删除待发记录。通知服务用 `eventId` 唯一约束处理重复投递。

**实测**：RabbitMQ 停机期间积压 4 条事件，恢复后自动清零。重新投递其中一条事件，通知库仍只保存一条对应记录。

### 6.3 从监控指标定位到一次请求

先用 Grafana 比较商品两个实例的流量和平均响应时间，再到 Zipkin 选择一次购买请求，查看网关、购买、商品和用户服务各自耗时。后台补发与同步请求可能属于不同的追踪记录，可用订单号和事件编号继续核对。

![监控与持续集成](docs/images/observability.png)

| Grafana 实例指标 | Zipkin 调用链 |
|---|---|
| ![运行指标](docs/images/screens/grafana.png) | ![调用链](docs/images/screens/zipkin.png) |

### 6.4 测试与持续集成

```bash
bash scripts/test.sh
bash scripts/smoke-test.sh
bash scripts/e2e-test.sh --messages
```

本地 15 项 Maven 测试通过。端到端测试会写入测试账号、商品和订单。故障与配置刷新实验请在独立环境进行。[GitHub Actions](.github/workflows/verify.yml) 执行 Maven 测试、保存报告并构建五个镜像。推送到 main 后还在临时运行器部署，验证健康状态与交易通知，结束后释放环境。

### 6.5 技术文档与课程记录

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
