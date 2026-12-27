# 商小淘 · 校园二手交易

商小淘支持注册、登录、发布闲置、审核上架、面交下单、取消、确认收货和查看历史订单。项目使用 Java 25、Spring Boot、Spring Cloud、Nacos、MySQL 和 RabbitMQ，通过 Docker Compose 启动。浏览器统一访问 [本机网关 18088](http://127.0.0.1:18088/index.html)。

## 课程作业进度 · 第 01–12 周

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

## 系统架构

```mermaid
flowchart LR
    web[浏览器] -->|18088| gw[网关 · JWT]
    gw --> user[用户服务]
    gw --> purchase[购买服务]
    gw --> products[商品服务 · 两个实例]
    purchase -->|OpenFeign| products
    products -->|OpenFeign| user
    user --> users[(用户库)]
    products --> goods[(共享商品库)]
    purchase --> orders[(购买库 t_order)]
    purchase -->|订单事件| mq[RabbitMQ]
    mq --> notify[通知服务] --> ndb[(通知库)]
    gw -->|查询消息| notify
    nacos[Nacos] -.服务发现.-> gw
    nacos -.动态配置.-> purchase
```

| 市场首页 | 购买回放与源码定位 |
|---|---|
| ![商品列表](docs/demo/market.png) | ![购买请求、响应和行锁](docs/demo/replay.png) |

## 运行演示

首次部署请先完成下方[运行与验证](#运行与验证)中的环境配置。

已配置的 Mac 上双击 **启动答辩.command**。Docker 就绪后，浏览器打开[交易页面](http://127.0.0.1:18088/index.html)。服务已运行时，直接打开页面即可。

**桌面演示**　点「体验市场 → 创建一轮演示」，本机创建买卖双方并上架五件商品。普通注册登录从「我的」进入。演示市场仅显示本轮账号的商品，刷新保留本标签页会话。「我的 → 新一轮演示」会新增数据。

**本机重复练习**　学号 `1` 登录后，点「我的 → 重置演示商品 → 确认重新上架」。先取消自己的本轮待面交订单，再恢复当前轮次的已售商品，保留商品编号和旧消息。回放里查看 `POST /api/products/demo/reset` 的 `restored`，重复操作应返回 0。无需另建账号。当前仅开放用户 ID 39、卖家 38 或 40、商品 63 至 72。其他轮次不显示按钮。该接口默认关闭，本机通过 .env 的 DEMO_RESET_ENABLED、DEMO_RESET_BUYER、DEMO_RESET_SELLER 和 DEMO_RESET_IDS 开启并限定范围。关闭时设 DEMO_RESET_ENABLED=false 并重新创建两个商品容器。

**手动答辩**　从「体验市场」或「我的 → 新一轮演示」点「准备手动演示」。备货完成后记录从头开始。用新学号、昵称和至少 8 位测试密码注册，再输入密码登录。选教材，点「立即购买 → 确认购买」，进入「订单 → 我买到的」查看待面交订单。可以取消后重新下单，面交后点「确认收货」，再查看消息。期间不要刷新网页。

**答辩回放**　按 Shift + D 或点顶部「答辩回放」。左侧选「确认购买」，对照请求、响应与源码。切换代码下拉框可看 ProductRepository 行锁，点击文件名跳到 VS Code。点「连查商品 6 次」查看每个实例的返回。Esc 返回市场。回放仅在当前网页内存中，刷新或点「清空记录」会清除回放，交易数据保留。详情见[答辩路线](答辩路线.md)。

**源码定位**　启动脚本用 Python 3 扫描方法并生成仅供本机使用的 frontend/source-map.json。移动项目或修改 Java 后可运行 `python3 scripts/source-map.py`，刷新浏览器。该文件含选定源码片段和本机路径，不提交 Git。面板记录真实 HTTP 响应，方法列表按正常业务逻辑映射，不代表逐方法追踪。

## 打开项目先看哪里

| 位置 | 用途 |
|---|---|
| [frontend](frontend) | index.html 是页面，market.js 负责交易，inspector.js 负责答辩面板。[旧版分步演示](http://127.0.0.1:18088/walkthrough.html) 使用 demo.js |
| [services](services) | 当前五个 Java 服务。controller 接请求，service 做业务判断，client 调别的服务，repository 访问数据库 |
| [compose.yaml](compose.yaml) | 容器、端口、依赖、数据卷和第二个商品实例 |
| [pom.xml](pom.xml) | 聚合五个 Maven 模块 |
| [database](database) | 四个库的表结构、业务账号和初始数据 |
| [scripts](scripts) | 运行检查和实验，见下表 |
| [docs](docs) | [作业记录](docs/homework)、[配置](docs/configuration.md)、[分库](docs/database.md)、[认证](docs/security.md)、[消息](docs/messaging.md) |
| [monolith](monolith) 和 [archive](archive) | 前者是课程要求保留的单体版。后者保存旧用户服务、期中脚本和旧 README，不参与当前构建 |

## 一笔购买经过哪些代码

网页统一访问本机 18088，映射到网关容器 8080。用户、商品、购买、通知分别监听 8081、8082、8083、8084，本机调试端口与容器端口一致。两个商品实例都向 Nacos 注册各自的容器地址和 8082 端口，只有实例 A 发布本机端口。下表列出本机端口。

| 服务 | 端口 | 关键代码 |
|---|---:|---|
| gateway-service | 18088 | [AuthGlobalFilter](services/gateway-service/src/main/java/com/zjgsu/jby/gateway/security/AuthGlobalFilter.java) 验证 JWT，按路径选择服务 |
| user-service | 8081 | [AuthService](services/user-service/src/main/java/com/zjgsu/jby/service/AuthService.java) 登录签发令牌，用户服务保存信用分 |
| product-service | 8082 | [UserClient](services/product-service/src/main/java/com/zjgsu/jby/client/UserClient.java) 用 OpenFeign 查用户，[ProductService](services/product-service/src/main/java/com/zjgsu/jby/service/ProductService.java) 检查自购、在售和信用分，[ProductRepository](services/product-service/src/main/java/com/zjgsu/jby/repository/ProductRepository.java) 行锁 |
| purchase-service | 8083 | [PurchaseService](services/purchase-service/src/main/java/com/zjgsu/jby/service/PurchaseService.java) 检查购买开关，调用 [ProductClient](services/purchase-service/src/main/java/com/zjgsu/jby/client/ProductClient.java)，成功后发事件 |
| notification-service | 8084 | [PurchaseCompletedListener](services/notification-service/src/main/java/com/zjgsu/jby/notification/listener/PurchaseCompletedListener.java) 消费 RabbitMQ 消息，写入独立 MySQL 通知库（本机 13309，容器 3306） |

**请求顺序**　网关 → 购买 → 商品 → 用户。购买库先保存订单快照，商品服务锁行预留。买家确认后才售出。详见[时序图](docs/service-communication.md)。

**演示边界**　购买库保存订单和历史，跨库超时请在订单详情重试原操作。通知按 eventId 去重并持久化，发布失败只记日志。买家编号来自网关验签，审核由商品卖家操作，仅用于本机课程演示。两副本共享商品库，扩容不会消除数据库单点故障。

## 运行与验证

本机已配置环境。换电脑时先安装 Docker Compose，按 [.env.example](.env.example) 创建本地 .env 并填写凭据，已有配置请保留。先运行 `docker compose up -d nacos`，访问 [Nacos 控制台](http://127.0.0.1:18080) 完成管理员初始化，确保口令与本地配置一致。按[配置说明](docs/configuration.md) 准备命名空间，然后运行 `docker compose up -d --build`。修改 Java 后也要重新构建，双击启动默认复用本地镜像。

旧数据卷升级时先备份商品库和购买库，启动两个数据库后执行 `bash scripts/init-orders.sh`，再构建服务。脚本只补建表和列，旧商品没有买家记录，无法反推旧订单。

在仓库根目录按需执行一行。Java 测试用 JDK 25 和 Maven，业务脚本需要 Bash、curl 和 jq。

| 命令 | 验证内容 |
|---|---|
| `./scripts/test.sh` | 清理旧编译结果并运行 Maven 测试，关闭测试环境中的 Nacos |
| `./scripts/smoke-test.sh` | Nacos 控制台和五个服务的健康检查 |
| `./scripts/auth-test.sh` | 登录、令牌和角色校验 |
| `./scripts/e2e-test.sh` | 建立测试用户，经过网关完成四次购买 |
| `./scripts/e2e-test.sh --failure` | 额外停掉两个商品实例，核对 503、数据库快照、恢复后的购买和读回。[实测记录](docs/homework/week-08/index.md) |
| `./scripts/message-test.sh` | 触发购买，检查通知和消息队列 |
| `./scripts/scaling-test.sh` | 单实例 → 双实例 → 停原实例 → 缩回单实例。结束后运行 `docker compose up -d product-service-replica` 恢复双实例 |
| `./scripts/config-test.sh` | 写入 Nacos 测试配置并验证刷新，演示期间不要运行 |

故障和扩容实验会改变容器状态，请分开执行。停止本地项目用 `docker compose stop`。已有数据库升级时先阅读分库说明，日常启动无需运行迁移脚本。
