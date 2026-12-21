> 历史快照。下文路径相对旧仓库根目录，运行请看[当前说明](../README.md)。

# 商小淘 · 校园二手交易平台

当前开发入口为 `services/`，根 `pom.xml` 统一聚合五个服务。`monolith/` 与根 `user-service/` 为历史演进目录，保留以便对照课程作业，请勿在两份源码之间重复修改。

## 期末演示

在已配置好 .env 与 Docker Desktop 的本机双击 **启动答辩.command**，或打开 [交易页面](http://127.0.0.1:8080/index.html)。页面来自 frontend/，由网关同源提供。脚本复用已有镜像，修改 Java 后需重新构建对应镜像。

按页面顺序操作，在上架后、购买后各点一次连续查询。每轮创建测试数据，刷新不会删除数据。详见 [答辩路线与课件核对](答辩路线.md)。

## 项目结构

```text
microservices-practice-2423040225/
├── services/                  # 当前开发与部署入口
│   ├── gateway-service/       # 8080：统一入口、JWT 验签、路由转发
│   ├── user-service/          # 8081：登录签发 JWT、用户注册/查询、管理端
│   ├── product-service/       # 容器 8080 / 宿主机 8082：商品发布、审核与状态流转
│   ├── notification-service/  # 8084：消费 RabbitMQ 消息并提供通知查询
│   └── purchase-service/      # 8083：发现商品服务并转发购买请求
├── pom.xml                    # Maven 聚合五个服务
├── compose.yaml               # 编排网关、四个业务服务、三个 MySQL 实例、RabbitMQ 与 Nacos
├── .env.example               # 本地环境配置模板（含 JWT 与内部密钥占位符）
├── database/                  # 按库拆分的建表、账号初始化与种子数据
├── scripts/
│   ├── smoke-test.sh          # 健康检查
│   ├── auth-test.sh           # 网关鉴权自动测试（401/403/200/防绕过）
│   ├── config-test.sh         # Nacos 配置读取与动态刷新验证
│   ├── migrate-databases.sh   # 三个独立库的补建/初始化
│   └── verify-midterm.py      # HTTP 业务链路验收
├── docs/
│   ├── homework/              # 各周作业与记录
│   ├── security.md            # 认证流程、角色权限、网关路由表
│   └── midterm/               # 期中技术核查与文字说明
├── monolith/                  # 历史工程，仍提供 Maven Wrapper，原 SQL 供课程对照
└── user-service/              # 历史用户服务，供课程对照
```

用户和商品服务内部按 `controller`（接口）、`service`（业务）、
`repository`（数据访问）、`entity`（数据库映射）和 `dto`（请求与响应）组织。
购买服务目前只有轻量转发入口，尚未引入独立订单持久化。
各服务的 `src/main/resources/application.yml` 保存运行配置。

构建当前全部服务：`./monolith/mvnw -f pom.xml -DskipTests package`。运行入口为根目录 `compose.yaml`，配置参考 `.env.example`，不要覆盖已有 `.env`。

## 统一入口与认证

对外只暴露网关 `http://127.0.0.1:8080`，业务服务端口仅绑定回环地址供调试。

| 路由 | 目标服务 | 鉴权 |
|---|---|---|
| `/api/auth/**`、`/api/users/**`、`/api/admin/**` | user-service | 登录/注册公开，其余需 JWT，管理端需 ADMIN |
| `/api/products/**` | product-service | 需 JWT |
| `/api/notifications/**` | notification-service | 需 JWT |
| `/api/purchases/**` | purchase-service | 需 JWT |

端口对照（宿主机均只绑定 `127.0.0.1`）：

| 组件 | 宿主机端口 | 容器端口 | 说明 |
|---|---|---|---|
| gateway-service | 8080 | 8080 | 唯一对外入口，健康检查 `/actuator/health` |
| product-service | 8082 | 8080 | 商品服务容器内仍监听 8080 |
| user-service | 8081 | 8081 | 登录、用户查询与管理端 |
| notification-service | 8084 | 8084 | 买家通知 |
| purchase-service | 8083 | 8083 | 购买请求转发 |
| mysql-user | 13306 | 3306 | `shangxiaotao_user` |
| mysql-product | 13307 | 3306 | `shangxiaotao_product` |
| mysql-purchase | 13308 | 3306 | `shangxiaotao_purchase` |

启动与验证：

```bash
cp .env.example .env      # 填入数据库密码、JWT_SECRET、GATEWAY_INTERNAL_SECRET
docker compose up -d --build
./scripts/smoke-test.sh   # Nacos、网关与三个业务服务健康检查
curl -s http://127.0.0.1:8080/actuator/health
./scripts/auth-test.sh
```

测试账号（密码仅用于课程演示，数据库只存 BCrypt 哈希）：

| 学号 | 密码 | 角色 |
|---|---|---|
| 2423040225 | Student@123 | STUDENT |
| 2423040999 | Student@123 | STUDENT |
| 2423040001 | Student@123 | STUDENT（低信用） |
| admin | Admin@123 | ADMIN |

认证流程、角色权限与防绕过说明见 [docs/security.md](docs/security.md)，本周作业记录见 [week-09](docs/homework/week-09/index.md)。

## 配置中心（Nacos Config）

三个业务服务通过 Nacos Config 集中读取非敏感配置，Compose 中的 `APP_ENV` 决定加载哪一套 Data ID。`dev` 与 `test` 使用独立命名空间隔离，产物与镜像不变。

| 命名空间 | 分组 | Data ID | 用途 |
|---|---|---|---|
| dev | SHANGXIAOTAO_GROUP | shangxiaotao-common-dev.yml | 环境名、价格上限、信用分门槛、分页上限、购买开关 |
| dev | SHANGXIAOTAO_GROUP | user-service-dev.yml | JWT 有效期 |
| dev | SHANGXIAOTAO_GROUP | product-service-dev.yml | 商品列表默认分页大小 |
| dev | SHANGXIAOTAO_GROUP | purchase-service-dev.yml | 购买服务日志级别 |
| test | SHANGXIAOTAO_GROUP | shangxiaotao-common-test.yml 等 4 个 | test 环境同名配置，取值不同 |

```bash
./scripts/config-test.sh      # 发布 dev/test 配置、校验服务读取、验证动态刷新
curl -s http://127.0.0.1:8082/actuator/appconfig | jq
```

- 配置变更后 `@RefreshScope` Bean 自动重建：分页大小、购买开关等无需重启或重新打包即可生效。
- 密码、JWT_SECRET、数据库口令等敏感值仍只通过 `.env` 注入，不写入 Nacos 和仓库；`.env` 已被忽略，模板见 `.env.example`。
- 完整 Data ID 说明、环境边界与排查方式见 [docs/configuration.md](docs/configuration.md)，本周记录见 [week-10](docs/homework/week-10/index.md)。

## 数据库按服务隔离

Compose 使用三个独立 MySQL 8.4.11 实例：`mysql-user`、`mysql-product`、`mysql-purchase`。每个实例只承载一个库，拥有独立数据卷和健康检查；账号只被授权访问自己的库。宿主机端口只绑定回环地址，分别为 13306、13307、13308。

| 服务 | 数据库实例 | 库 | 宿主机端口 |
|---|---|---|---|
| user-service | mysql-user | shangxiaotao_user | 127.0.0.1:13306 |
| product-service | mysql-product | shangxiaotao_product | 127.0.0.1:13307 |
| purchase-service | mysql-purchase | shangxiaotao_purchase | 127.0.0.1:13308 |

商品库保留 `seller_id` 作为业务引用，卖家资料仍由商品服务通过 HTTP 读取。现有购买入口继续调用商品服务更新商品状态。

- 新数据卷用 `docker compose up -d --build` 自动建库、授予权限并导入示例数据；`database/user`、`database/product`、`database/purchase` 下的脚本只初始化自己的库。
- 旧 `mysql-data` 卷保留在磁盘上但不再挂载，不自动迁移旧数据；需要回滚时可恢复旧的编排配置。
- 已有独立卷执行 `./scripts/migrate-databases.sh`，脚本会补建账号、表和种子数据，可重复执行。
- 分库账号的密码可在 `.env` 中独立配置。已有环境可以沿用 `MYSQL_PASSWORD`；改密码后重新执行迁移脚本以更新账号配置。
- 本机运行服务时，通过 `DB_URL`、`DB_USERNAME` 和 `DB_PASSWORD` 指向对应库。容器使用 Compose 注入的配置。

## 历史资料

<details><summary>展开期中记录、早期规划与旧接口示例（不作为当前运行步骤）</summary>

期中最新核查（2026-11-09）：以 Compose 实际绑定的 127.0.0.1 访问，健康、商品发布、审核、组合筛选、跨服务购买及持久化查询通过，价格、自购、重复发布与重复购买拦截符合预期。先前 localhost 返回的 404 不能代表个人项目故障，已更正。旧测试仍引用拆分前用户实体，需要迁移。详见 [期中说明](docs/midterm/期中汇报文字说明.md)。

以下保留历史项目规划与周作业记录，涉及“当前阶段”的表述以期中核查为准。

---

# 微服务课程项目


## 一、项目名称

**商小淘 ShangXiaoTao**

浙工商校园二手，小商淘好货。"商小淘"得名于浙工商学生的自称"浙小商"——"商"是浙工商的商，也是做买卖的商；"小淘"是爱淘货的小角色。从学生身份自然过渡到交易动作，自带校园认同感。



## 二、项目简介

商小淘是一个面向高校学生的校园二手交易系统，支持商品发布、分类浏览、即时聊天、订单交易和信用评价等核心功能。与闲鱼等通用平台不同，商小淘聚焦校园场景，通过校园邮箱认证限定同校身份，以面对面交割取代物流邮寄，解决校内二手教材、电瓶车、电子产品等物品的精准匹配与信任交易问题。系统涵盖用户、商品、订单、聊天、评价、管理六大模块，后续将逐步演进数据库持久化、微服务拆分、认证授权、消息系统、事务管理、监控运维和容器化部署。



## 三、业务背景

**校内大件物品难寻**：闲鱼搜索"二手电瓶车"匹配结果分散在校外，校内沟通成本高。商小淘限定校园范围内发布与搜索，结果精准聚焦同校。

**二手教材价格偏高**：浙工商书店二手教材定价不透明，缺少议价空间。商小淘让学生自主定价、即时协商，价格灵活透明。

**信任与安全**：校外交易风险高，身份难以验证。商小淘通过校园邮箱认证和信用评价体系，确保同校身份可信。

**交割不便**：校外交易需跨区域邮寄或面交，成本高。商小淘校内面对面交割，零物流成本。

闲鱼 2024 年已上线"学生鱼"频道攻校园市场，说明赛道被大厂认可，但"学生鱼"只是闲鱼的子频道而非独立品牌，独立校园平台仍有差异化空间。商小淘以浙工商为起点，扎根校园文化，做垂直深耕。



## 项目目标与适用场景

**目标**：学期结束前上线一个可试用的 demo，覆盖用户注册、商品浏览、帖子发布、下单交易、校内小法庭等核心链路。支付环节初期采用模拟支付（线下当面交易为主），后续视商户资质申请情况再对接真实支付网关。

**适用场景**：浙工商校园内的二手物品流转，包括但不限于开学季教材低价获取、毕业季宿舍清仓、日常闲置物品（电瓶车、电子产品、日用品等）快速出手。



## 用户角色

主要用户为**学生群体**，同一学生可同时扮演买家和卖家两种角色，角色可随时互换。

**买家**：有购买需求的学生，核心需求是浏览帖子种草、在交易区直接搜索商品、与卖家沟通、下单支付、安全交割、交易后评价。

**卖家**：有闲置物品出售的学生，核心需求是发布帖子引流、在交易区上架商品、管理上下架、回复咨询、处理订单。

**管理员**：平台运营维护人员，负责商品审核、用户管理、举报处理和数据统计。初期可由开发者兼任。



## 功能模块

商小淘采用"内容引流 + 交易承接"的双区架构，借鉴小红书的内容种草模式和闲鱼的交易闭环，形成校园特色的二手交易生态。

### 1. 帖子发布区（内容引流）

模仿小红书的信息流模式，学生可以发帖分享好物推荐、闲置种草、开箱体验等内容，增加平台流量和用户粘性。帖子支持上传图片、撰写文字描述、添加话题标签。每篇帖子下方可以直接挂载商品链接，看到喜欢的内容可以一键跳转到交易区对应的商品页。这个设计让平台不只是冷冰冰的商品列表，而是有温度的校园内容社区——有人发帖"毕业季清仓宿舍好物"，下面挂着一串商品链接，看帖子的人顺手就能买。帖子互动数据（点赞、收藏、评论）也会影响商品的曝光权重，好内容带动好生意。

### 2. 交易区（商品承接）

商城式的商品列表，按分类分区展示：教材区、电子产品区、日用品区、大件物品区、服饰区等。

想直接买东西的人可以像逛淘宝一样按分类浏览、搜索筛选。每个商品页展示图片、标题、描述、价格、新旧程度、卖家信用分。交易区的商品和帖子区的挂链商品共享同一套商品数据，从帖子点进去和从交易区搜到的是同一个商品页。卖家可以单独在交易区上架商品，也可以先发帖子再挂链接，两条路径都能触达买家。

### 3. 用户模块

支持学号注册验证学生身份，确保同校可信。用户个人资料包括头像、昵称、院系、联系方式。系统根据交易历史和评价自动累计信用分，信用分影响搜索排序和帖子曝光。用户可收藏感兴趣的商品、关注常互动的卖家。

### 4. 订单模块

买家确认购买意向后生成订单，支持线上模拟支付或线下当面支付。订单状态流转：待付款 → 待交割 → 已完成，或待付款/待交割 → 已取消。下单后未交割前可取消。买家和卖家可查看全部历史订单，区分买入和卖出。交割方式为校内面对面交割，零物流成本。

### 5. 聊天模块

买卖双方可基于商品发起一对一即时聊天，聊天中可直接分享商品卡片。沟通记录完整保存，作为交易凭证。双方在聊天中协商交割时间、地点和价格。售后问题也优先通过聊天私下沟通解决，沟通记录留存备查。

### 6. 小法庭模块（纠纷仲裁）

仿照闲鱼小法庭机制，当买卖双方售后协商不成时，可发起校内公开小法庭。发起方提交纠纷描述和证据截图，平台在校内公开展示案件，由同校学生投票仲裁。投票设有时间窗口（如 48 小时），达到一定票数阈值后出裁决结果。小法庭记录纳入双方信用档案，既是纠纷解决机制，也增强了平台的自治氛围和社区参与感。

### 7. 管理模块

管理员负责新发布商品和帖子的合规审核，处理用户举报，管理违规账号，查看平台数据统计（交易量、活跃用户、热门分类、帖子互动量等）。



## 核心业务流程

完整交易流程：用户通过校园邮箱注册并验证身份 → 浏览帖子区种草或直接进交易区搜索商品 → 看到心仪商品后与卖家发起聊天协商 → 协商一致后买家下单 → 买家支付（线上模拟或线下当面）→ 约定时间和地点校内面对面交割 → 买家确认收货，交易完成 → 双方互相评价。售后环节全凭双方私下沟通解决；若协商不成，任一方可发起校内公开小法庭，由同校学生投票仲裁。

帖子引流路径：

卖家发帖分享好物 → 帖子下方挂载商品链接 → 买家浏览信息流被种草 → 点击链接跳转交易区商品页 → 进入上述交易流程。



## 项目范围

### 当前阶段实现的内容

项目选题确定与业务背景梳理；用户角色定义与需求分析；功能模块划分与详细设计（帖子区 + 交易区双区架构）；核心业务流程梳理（含小法庭纠纷机制）；后续课程演进方向规划；README 项目文档编写。

### 暂不实现的内容

真实支付网关对接（需商户证书等支付资质，初期以模拟支付和线下当面交易替代）；真实即时通讯系统（后续用 WebSocket 实现，初期以简易消息表模拟）；完善的内容推荐算法（初期按时间倒序，后续引入协同过滤）；前端页面开发（本周聚焦后端功能规划）；生产环境部署（后续课程逐步实现 Docker 容器化）；AI 内容审核（初期人工审核，后续接入 NLP 自动过滤）；跨校区联动（初期限定浙工商校内，后续视发展扩展）。



## 后续课程演进方向

**认证授权**：Spring Security + JWT 令牌鉴权，校园邮箱验证码确保学生身份，基于角色的访问控制（学生/管理员），敏感操作二次验证。

**服务拆分**：按业务域拆分为用户服务、帖子服务、商品服务、订单服务、聊天服务、小法庭服务、管理服务，通过 Spring Cloud + Nacos 实现服务注册发现与配置中心，API 网关统一路由。

**消息系统**：WebSocket 实现一对一实时聊天和消息推送，RabbitMQ 处理异步通知（订单状态变更、帖子互动提醒、小法庭开庭通知），消息持久化保障离线消息不丢。

**事务管理**：订单创建 + 扣减库存 + 支付确认的分布式事务一致性，采用 Seata AT 模式保障；小法庭投票达阈值后自动触发裁决状态变更，需保证原子性。

**监控运维**：ELK 收集应用日志，Prometheus + Grafana 监控 JVM 指标和业务指标（订单量、帖子上报量、小法庭发起数），SkyWalking 链路追踪定位跨服务调用瓶颈，告警规则覆盖异常订单和违规内容。

**容器化部署**：Docker 容器化每个微服务，Nginx 反向代理和负载均衡，Jenkins CI/CD 自动构建部署，初期单机 Docker Compose 编排，后续视需要扩展至多节点。



## 技术选型（规划）

| 层次     | 技术选型              | 说明               |
| -------- | --------------------- | ------------------ |
| 后端框架 | Spring Boot           | 课程核心框架       |
| 数据库   | MySQL                 | 主存储             |
| 缓存     | Redis                 | 热门商品、会话缓存 |
| 消息队列 | RabbitMQ              | 异步通知、订单事件 |
| 即时通讯 | WebSocket             | 聊天实时推送       |
| 认证     | Spring Security + JWT | 令牌鉴权           |
| 部署     | Docker + Nginx        | 容器化 + 反向代理  |



## 项目结构

```
microservices-practice-2423040225/
├── README.md                      # 项目入口文档
├── docs/
│   ├── project-proposal.md        # 项目提案（含 Week 04 流程/实体/规则）
│   ├── database.md                # 数据库设计（表结构、关系、约束）
│   └── homework/
│       ├── week-01/
│       │   ├── index.md           # Week 01 作业文档
│       │   └── screenshots/
│       ├── week-02/
│       │   ├── index.md           # Week 02 作业文档
│       │   └── screenshots/
│       ├── week-03/
│       │   ├── index.md           # Week 03 作业文档
│       │   └── screenshots/
│       └── week-04/
│           ├── index.md           # Week 04 作业文档
│           └── screenshots/
└── monolith/                      # Spring Boot 单体工程
    ├── pom.xml                    # Maven 配置（Spring Boot 4.0.7, Java 25）
    ├── mvnw, mvnw.cmd             # Maven Wrapper
    ├── sql/                       # schema.sql（建库建表）/ data.sql（测试数据）
    └── src/
        ├── main/
        │   ├── java/com/zjgsu/jby/
        │   │   ├── Application.java           # 启动类
        │   │   ├── controller/                # UserController、ProductController
        │   │   ├── dto/                       # 请求/响应 DTO
        │   │   ├── entity/                    # User、Product 与枚举
        │   │   ├── exception/                 # 业务异常 + GlobalExceptionHandler
        │   │   ├── repository/                # UserRepository、ProductRepository
        │   │   └── service/                   # UserService、ProductService（业务规则）
        │   └── resources/
        │       └── application.yml            # MySQL 连接配置
        └── test/
            ├── java/com/zjgsu/jby/
            │   ├── ApplicationTests.java              # 启动测试
            │   ├── repository/UserRepositoryTest.java # Repository 读写
            │   ├── service/ProductServiceTest.java    # Service 业务规则
            │   └── controller/ProductApiTest.java     # API 正常/错误响应
            └── resources/application-test.yml         # H2 测试库配置
```



## 四、目标用户

**买家**：有购买需求的学生，核心需求是搜索商品、与卖家沟通、下单支付、安全交割、交易评价。

**卖家**：有闲置物品出售的学生，核心需求是快速发布商品、管理上下架、回复咨询、处理订单。

**管理员**：平台运营维护人员，负责审核商品合规性、处理举报、管理用户、数据统计。

买家与卖家角色可互换，同一学生既可买也可卖。

**典型用户画像**：在校学生在开学季低价获取教材、电子产品、生活用品，日常出售闲置回血；毕业班学生在毕业季批量转手教材、宿舍用品、电瓶车等大件快速清仓；教职工偶发性转让闲置书籍、器材。



# 微服务课程作业仓库

## 基本信息

- **课程**：微服务开发（Microservices Practice）
- **学校**：浙江工商大学（ZJGSU）
- **姓名**：蒋博宇
- **学号**：2423040225
- **GitHub**：[jjjiang77](https://github.com/jjjiang77)

## 仓库用途

本仓库用于存放 **微服务开发课程** 的所有作业（homework），包含需求分析、项目实现、测试、部署和文档整理。

## 工程运行说明

### 环境要求

- **Java**: 25（或更高版本）
- **Maven**: 3.9+（项目内置 Maven Wrapper，无需单独安装）
- **Spring Boot**: 4.0.7

### 启动应用

```bash
cd monolith
./mvnw spring-boot:run
```

启动后访问以下地址验证：

| 接口 | 地址 | 说明 |
|------|------|------|
| 问候接口 | http://localhost:8080/api/hello | 返回项目名称和运行状态 |
| 健康检查 | http://localhost:8080/actuator/health | 返回 `{"status":"UP"}` |

### 运行测试

```bash
cd monolith
./mvnw test
```

测试使用 H2 内存库（`src/test/resources/application-test.yml`），无需本地 MySQL 即可重复执行：每个测试方法在事务中自动造数并回滚。

### 本地 MySQL 配置

```bash
brew install mysql                        # 1. 安装（macOS）
brew services start mysql                 # 2. 启动服务
mysql -u root < monolith/sql/schema.sql   # 3. 建库 + 建表（含主键/唯一/外键/CHECK/索引）
mysql -u root < monolith/sql/data.sql     # 4. 导入可重复执行的测试数据
mysql -u root -e "CREATE USER IF NOT EXISTS 'shangxiaotao'@'localhost' IDENTIFIED BY '<本地数据库密码>'; GRANT ALL PRIVILEGES ON shangxiaotao.* TO 'shangxiaotao'@'localhost'; FLUSH PRIVILEGES;"   # 5. 创建应用账号
```

连接配置在 `monolith/src/main/resources/application.yml`，默认 `jdbc:mysql://localhost:3306/shangxiaotao`，用户名 `shangxiaotao` / 密码 `<本地数据库密码>`，可用环境变量覆盖：

```bash
DB_USERNAME=root DB_PASSWORD=你的密码 ./mvnw spring-boot:run
```

### REST 接口

| 方法 | 路径 | 说明 | 成功状态码 |
|------|------|------|-----------|
| POST | /api/users | 注册学生（学号唯一，重复返回 409） | 201 |
| GET | /api/users/{id} | 查询用户 | 200 |
| POST | /api/products | 发布商品，状态为 PENDING | 201 |
| GET | /api/products | 分页浏览，支持 status / category / sellerId 过滤 | 200 |
| GET | /api/products/{id} | 商品详情 | 200 |
| POST | /api/products/{id}/approve | 审核上架 PENDING → ON_SALE | 200 |
| POST | /api/products/{id}/purchase | 买家下单 ON_SALE → SOLD | 200 |
| POST | /api/products/{id}/off-shelf | 卖家下架 ON_SALE → OFF_SHELF | 200 |

### curl 示例

```bash
# 1. 注册卖家（id=1）与买家（id=2）
curl -i -X POST http://localhost:8080/api/users -H 'Content-Type: application/json' \
  -d '{"studentId":"2423040225","nickname":"小商同学","department":"计算机科学与技术学院"}'
curl -i -X POST http://localhost:8080/api/users -H 'Content-Type: application/json' \
  -d '{"studentId":"2423040999","nickname":"淘淘买家","department":"统计与数学学院"}'

# 2. 卖家发布商品：201 + status=PENDING
curl -i -X POST http://localhost:8080/api/products -H 'Content-Type: application/json' \
  -d '{"title":"考研数学复习全书","description":"九成新，校内面交","price":45.00,"category":"TEXTBOOK","conditionLevel":"LIKE_NEW","sellerId":1}'

# 3. 审核上架并浏览在售商品
curl -i -X POST http://localhost:8080/api/products/1/approve
curl -i "http://localhost:8080/api/products?status=ON_SALE&page=0&size=10"

# 4. 买家下单：200 + status=SOLD
curl -i -X POST http://localhost:8080/api/products/1/purchase -H 'Content-Type: application/json' -d '{"buyerId":2}'

# 5. 业务规则拦截：价格 5000 元超过上限 2000，返回 422 PRICE_OUT_OF_RANGE
curl -i -X POST http://localhost:8080/api/products -H 'Content-Type: application/json' \
  -d '{"title":"高端电瓶车","price":5000.00,"category":"LARGE_ITEM","conditionLevel":"GOOD","sellerId":1}'
```

### Docker 容器化（Week 05）

`Dockerfile`、`.dockerignore` 位于 `monolith/`；`compose.yaml`、`.env.example` 位于仓库根目录，构建上下文指向 `./monolith`。Compose 编排 `app`（本工程）与 `mysql`（MySQL 8.4.11）两个服务，应用通过服务名 `mysql` 连接数据库，MySQL 数据存放在命名数据卷 `mysql-data`，并配置健康检查让应用等数据库就绪后再启动。

**1. 准备配置模板**

```bash
cp .env.example .env      # 按需修改密码与端口；真实 .env 已被 .gitignore 忽略
```

**2. 一键启动**

```bash
docker compose up -d --build
```

**3. 查看状态与日志**

```bash
docker compose ps
docker compose logs -f app
```

**4. 停止与清理**

```bash
docker compose down        # 停止并删除容器，保留命名数据卷 mysql-data（数据不丢）
docker compose down -v     # 连同数据卷一起删除（会清空数据，谨慎使用）
```

**健康接口**

```bash
curl -i http://localhost:8080/actuator/health
```

**业务 API 示例（容器端口映射到本机 8080）**

```bash
# 创建①：注册卖家用户（201）
curl -i -X POST http://localhost:8080/api/users -H 'Content-Type: application/json' \
  -d '{"studentId":"2423040225","nickname":"小商同学","department":"计算机科学与技术学院"}'

# 创建②：卖家发布商品（201 + status=PENDING）
curl -i -X POST http://localhost:8080/api/products -H 'Content-Type: application/json' \
  -d '{"title":"考研数学复习全书","description":"九成新，校内面交","price":45.00,"category":"TEXTBOOK","conditionLevel":"LIKE_NEW","sellerId":1}'

# 查询①：分页浏览在售商品（200）
curl -i "http://localhost:8080/api/products?status=ON_SALE&page=0&size=10"

# 查询②：商品详情（200）
curl -i http://localhost:8080/api/products/1
```

### 当前尚未实现的业务能力

本周已实现商品发布与浏览链路，并完成 Docker 容器化交付。以下功能尚未实现：

- 认证授权（Spring Security + JWT 校园邮箱验证）
- 即时聊天（WebSocket）
- 帖子发布与内容社区
- 小法庭纠纷仲裁
- 支付系统（初期模拟支付）
- 监控运维（日志收集、链路追踪、Prometheus 指标）
- 生产部署增强（Nginx 反向代理、CI/CD 自动构建部署）

## 目录结构

```
.
├── README.md
├── compose.yaml                  # 一键编排 app + MySQL 8.4.11
├── .env.example                  # 环境变量模板（复制为 .env）
├── docs/
│   ├── project-proposal.md
│   └── homework/
│       ├── week-01/
│       ├── week-02/
│       └── week-03/
└── monolith/                     # Spring Boot 单体工程
    ├── Dockerfile                # 多阶段构建（Maven 构建 → JRE 运行）
    ├── .dockerignore
    ├── pom.xml
    ├── mvnw, mvnw.cmd
    ├── sql/
    │   ├── schema.sql            # 建库建表（主键/唯一/外键/CHECK/索引）
    │   └── data.sql              # 可重复执行的测试数据
    └── src/
        ├── main/java/com/zjgsu/jby/
        │   ├── Application.java
        │   ├── controller/       # HelloController / UserController / ProductController
        │   ├── dto/              # 请求与响应对象
        │   ├── entity/           # User / Product + 枚举
        │   ├── exception/        # 业务异常与全局异常处理
        │   ├── repository/       # Spring Data JPA
        │   └── service/          # UserService / ProductService（业务规则）
        ├── main/resources/
        │   ├── application.yml   # MySQL 连接
        │   └── …
        └── test/
            ├── java/com/zjgsu/jby/…            # Repository / Service / API 测试
            └── resources/application-test.yml  # H2 测试库
```

## 作业进度

| 周次 | 作业 | 状态 |
|---|---|---|
| Week 01 | 开发环境与个人仓库 | ✅ 已完成 |
| Week 02 | 项目选题与功能规划 | ✅ 已完成 |
| Week 03 | Spring Boot 工程创建与启动测试 | ✅ 已完成 |
| Week 04 | 单体应用与数据库持久化 | ✅ 已完成 |
| Week 05 | Docker 容器化（Dockerfile + Compose） | ✅ 已完成 |
| Week 06 | 服务拆分与本地编排 | ✅ 已完成 |
| Week 07 | 服务注册与发现 | ✅ 已完成 |
| Week 08 | 服务通信与负载均衡 | ✅ 已完成 |

## Week 07 服务注册与发现

个人项目与课堂选课系统分别维护。个人服务使用 `PERSONAL_GROUP`，课堂使用 `COURSE_GROUP`。实现与验证记录见 [Week 07](docs/homework/week-07/index.md)，服务通信说明见 [服务通信](docs/service-communication.md)。

本地 `.env` 需补充 `.env.example` 中的 Nacos 配置，不要覆盖已有数据库密码。Token 密钥须为至少 32 字节随机值的 Base64 编码。先执行 `docker compose up -d nacos`，打开 `http://localhost:18080/` 完成管理员密码初始化，将实际密码填入本地 `NACOS_PASSWORD`，再执行 `docker compose up -d --build`。控制台端口为 18080，8848 为服务端口，9848 为 SDK 通信端口，均只映射本机。控制台选择默认命名空间及 `PERSONAL_GROUP` 查看实例。

根目录执行 `./scripts/smoke-test.sh` 检查 Nacos 控制台、网关与三个业务服务的健康接口（`HEALTH_URLS` 可用“名称=地址”覆盖）；脚本失败返回非零。跨服务购买、依赖下线与恢复、双实例轮询和故障注入均由 `scripts/e2e-test.sh` 验证，详见 [Week 08](docs/homework/week-08/index.md)。


</details>
