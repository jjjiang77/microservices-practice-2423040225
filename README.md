# 商小淘 · 校园二手交易平台

## 1. 项目介绍

### 1.1 项目背景和目标

商小淘是基于《微服务开发与实践》课程开发的校园二手交易平台。项目从同学们转让教材、数码设备和生活用品的场景出发，把分散在聊天群里的商品信息、购买意向和交接进度集中到一个平台上。

**业务目标**是让卖家能够发布和管理闲置物品，让买家能够查找商品、下单预留，并在校内面交后确认收货。双方可以查询交易记录，平台不处理在线支付。

**课程目标**是将早期单体应用逐步拆分为可独立部署的服务，用一笔真实交易验证服务发现、跨服务调用、数据一致性、异步通知和故障恢复。

### 1.2 功能描述

| 功能分类 | 使用者 | 主要操作 |
|---|---|---|
| 账号管理 | 全体用户 | 注册、登录、本地退出，查看个人发布记录 |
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

#### 构建与部署版本

| 范围 | 版本基线 | 核对位置 |
|---|---|---|
| Java 与框架 | JDK 25、Spring Boot 4.0.7、Spring Cloud 2025.1.0、Spring Cloud Alibaba 2025.1.0.0 | [服务 POM](services/purchase-service/pom.xml) |
| 服务治理与容错 | Nacos v3.2.4、Resilience4j 2.3.0 | [基础编排](compose.yaml)、购买服务 POM |
| 存储与消息 | MySQL 8.4.11、RabbitMQ 4.3.6-management | [基础编排](compose.yaml) |
| 可观测性 | Prometheus v3.5.0、Grafana 12.1.0、Zipkin 3 | [监控编排](compose.monitoring.yaml) |

Zipkin 只固定主版本。镜像标签可能更新，不能据此保证不同时间构建的镜像逐字节一致。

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

#### 为什么使用四个 MySQL 容器？

每个服务有独立的数据库进程、账号和数据卷，便于单独停启和观察故障影响。四个实例各自维护缓冲池与连接，会增加内存成本，且仍共享宿主机。资源有限时可考虑一个 MySQL 实例内按服务划分四个 Schema 并分别授权，代价是数据库进程故障会同时影响四个服务。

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

**初始化范围**：可先查阅 [8 个 Data ID 及配置值](docs/configuration.md#二命名空间与-data-id)和[发布命令](scripts/config-test.sh#L31-L134)。`--init-only` 完成登录、命名空间创建和配置发布后退出，不执行后面的分页及购买开关实验。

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
| GET | /notifications/{userId} | 查询站内通知 | 仅本人 |
| GET | /notifications | 跨用户通知列表（每人最近 100 条，[无全局上限](docs/api.md)） | 仅管理员 |
| GET | /notifications/summary | 当前列表的数量和事件类型 | 仅管理员 |

#### 身份与授权边界

网关验证 JWT 后转发用户编号和角色。通知服务先核验网关内部凭据，再校验个人通知的路径编号与当前用户是否一致。未登录经网关返回 401，身份不符合接口要求返回 403。升级时需要同时更新 Compose 配置并重建通知服务。

退出登录会移除浏览器 `sessionStorage` 中的会话。服务端没有即时撤销名单，已签发的令牌在过期前仍可能有效。以登录返回的 `expiresIn` 为准，课程 dev 配置为 1,800 秒，本地缺省值为 3,600 秒。当前 HS256 方案由用户服务和网关共享密钥。若需要分离签发与验签权限，可改用非对称签名并向网关分发公钥。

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

#### 商品能否出售，由哪个服务决定？

**商品服务决定商品是否可售，购买服务驱动订单流程。** 商品库的状态和预留归属决定一次预留能否成功。两个商品实例都在事务中锁定同一商品行后检查状态。订单库的 `active_product` 唯一约束只限制同一商品的活动订单数，无法替代商品库的判断。

| 买家操作 | 订单先进入 | 商品服务提交 | 订单最终状态 |
|---|---|---|---|
| 下单 | `CREATING` | `ON_SALE → RESERVED` | `PENDING_HANDOVER` |
| 确认收货 | `CONFIRMING` | `RESERVED → SOLD` | `COMPLETED` |
| 取消 | `CANCELLING` | `RESERVED → ON_SALE` | `CANCELLED` |

表中列出成功路径。若商品已预留而购买服务在写回前宕机，两库可能分别停在 `RESERVED` 和 `CREATING`。买家可从原订单重试，购买服务沿原方向执行，商品服务按订单号和目标状态识别重复操作。

**恢复边界**：当前没有定时对账、预留过期或自动补偿。无人重试时，商品可能一直被占用。若增加对账任务，应先按订单号核实预留归属，再决定补写订单还是释放商品。仅凭请求超时直接释放，可能撤销一笔已经成功的交易。

#### 熔断保护覆盖哪些调用？

[购买服务](services/purchase-service/src/main/java/com/zjgsu/jby/service/PurchaseService.java) 在进程内共用一个名为 `product` 的熔断器。它包住读取快照和写入商品状态两个方法，既不区分读写，也不区分商品实例 A、B。一个副本的故障可能影响发往健康副本的请求。

| 参数 | 当前值 | 含义 |
|---|---|---|
| Feign 超时 | 连接 3,000 ms，读取 5,000 ms | 分别限制建立连接和等待读取，不是整笔订单的总时限 |
| 计数窗口 | 最近 10 次，至少 5 次 | 有效样本不足 5 次时不按失败率打开熔断器 |
| 失败率 | ≥ 60% | 忽略 Feign 4xx 业务响应。例如 5 次有效调用失败 3 次即达到阈值 |
| 恢复探测 | 打开 15 秒后允许半开，最多 2 次探测 | 等待期结束后由后续调用触发探测，不能据此承诺 15 秒恢复 |

查询商品详情可以有限重试。写入超时后先查订单，再对中间状态订单执行 `POST /api/purchases/{id}/retry`。不要只凭 503 就重发创建订单请求。两个商品实例全部停机的实验中，下单返回 503，商品记录未变化；恢复后原订单可继续处理。

#### 单副本下线时为什么出现过 500？

- **现象**：双实例运行时 8 次查询各命中 4 次。停掉一个副本 10 秒后，4 次查询中 1 次返回 500。另一次停副本 42 秒后，单实例完成订单 19。两个时间点仅是采样记录。
- **定位进度**：现有记录不能确定错误发生在网关还是下游。需对齐当次请求的追踪编号、网关所选实例、容器退出时间、Nacos 摘除时间和客户端实例列表，区分过期路由、在途连接中断及业务异常。
- **已处理的错误类型**：[网关过滤器](services/gateway-service/src/main/java/com/zjgsu/jby/gateway/UpstreamConnectionFilter.java) 将路由时直接抛出的 `ConnectException` 映射为 503，不改变下游已返回的 500，也不自动重试写请求。此映射不能证明历史故障的根因。
- **后续验证**：下线前先停止接收新流量并等待在途请求结束，再观测摘除与缓存刷新时间。目前未验证零停机切换。

#### 消息为什么可能重复，失败后会怎样？

**投递语义为至少一次（At-Least-Once）配合消费端幂等。** 订单状态与 Outbox 事件在订单库同一事务内提交。若 RabbitMQ 已确认接收，而购买服务在删除待发记录前退出，重启后会再次发送同一事件。通知库用 `eventId` 唯一键抑制重复写入。Broker 确认不代表消费者已完成处理。

| 失败位置 | 当前行为 | 限制 |
|---|---|---|
| 发布端 | 单个购买实例按 `seq` 每批读取最多 50 条，逐条等待确认，最长 5 秒。未确认、退回或异常时终止本批，任务结束约 1 秒后再试 | 持续失败的队首事件会阻塞后续投递。扩容前需增加租约或事务内抢占机制，并单独处理同一订单的顺序 |
| 消费端 | 处理异常交由监听器重试，耗尽后拒绝重新入队，由死信交换机路由至死信队列 | 失败事件需排查和重放，不能把待发表清零视为用户已收到通知 |

**实测**：RabbitMQ 停机期间积压 4 条，恢复后清零，通知库收到 4 个不同事件。再次投递其中一条，数据库中该事件仍只有一条通知。这验证了通知写入去重，未证明端到端恰好一次或全局有序。

### 6.3 从监控指标定位到一次请求

先用 Grafana 比较商品两个实例的流量和平均响应时间，再到 Zipkin 选择一次购买请求，查看网关、购买、商品和用户服务各自耗时。后台补发与同步请求可能属于不同的追踪记录，可用订单号和事件编号继续核对。

**平均值看不到长尾。** 当前面板展示请求速率、每秒 5xx 数和平均响应时间，未提供延迟分位数。若 99 次请求各耗时 10 ms，另一次耗时 5 s，平均值只有 59.9 ms。这是计算示例，不是实测结果。

后续可启用 HTTP 延迟直方图，按服务和路由聚合桶后计算 p50、p95、p99，同时展示同窗口内 5xx 请求数占总请求数的比例。每秒错误数与错误率应分别解读。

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

本轮 Maven 测试共 22 项，全部通过。Compose 验证单独统计。

| 验证层次 | 覆盖范围 |
|---|---|
| 模拟依赖与控制器测试 | 4 项商品客户端、3 项购买服务、5 项通知权限、2 项网关异常映射。使用模拟依赖或 MockMvc，不连接真实中间件 |
| Spring 上下文与认证 | 2 项启动检查和 3 项用户认证测试，使用 H2 测试环境 |
| Outbox 事务测试 | 3 项使用 H2 和模拟 RabbitTemplate，覆盖回滚、确认重试与消息退回 |
| Compose 端到端 | 使用真实 MySQL 和 RabbitMQ 验证交易、通知及故障恢复，结果见[验收记录](docs/testing.md) |

重复下单 409 来自串行请求。双实例分流和串行冲突检查均不能证明高并发下绝无重复订单，尚未执行多买家同时抢购同一商品的压力测试。

端到端测试会写入测试账号、商品和订单。故障与配置刷新实验请在独立环境进行。[GitHub Actions](.github/workflows/verify.yml) 执行 Maven 测试、保存报告并构建五个镜像。推送到 main 后还在临时运行器部署，验证健康状态与交易通知，结束后释放环境。

### 6.5 已知限制

| 当前边界 | 下一步验证或改进 |
|---|---|
| 未完成订单依赖用户重试 | 增加按订单号核对预留归属的对账任务，并验证无人操作时的恢复 |
| 熔断器共享读写和实例故障，切换期曾出现 500 | 关联下线时间与调用链，分别验证读写隔离和实例摘除 |
| 事件投递依赖单个购买实例，队首故障可能阻塞 | 增加失败隔离、积压告警和多实例任务抢占验证 |
| 退出无即时撤销，监控缺少长尾指标 | 分别验证令牌撤销时效和延迟分布 |

### 6.6 技术文档与课程记录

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
