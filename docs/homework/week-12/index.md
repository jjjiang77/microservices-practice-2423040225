# 第十二周 · 服务扩容与数据一致性

本周选择个人项目的 `product-service` 做应用扩容，验证双实例共享商品数据、停止原实例后的连续读写，以及恢复并缩容后的数据一致性。数据库复制、分片、Outbox 和 Saga 不在本次实践范围内。

## 一、扩容方案

### 对象与接口

- **service 职责**：`product-service` 负责商品发布、查询、审核、购买和下架，本周只验证读写，不修改业务逻辑。
- **数据位置**：`mysql-product` 容器的 `shangxiaotao_product` 数据库，商品持久化在 `t_product` 表；不是实例内存或容器本地文件。
- **统一请求入口**：`http://127.0.0.1:8080`（`gateway-service`）。
- **验证接口**：`POST /api/products` 创建商品，`GET /api/products/{id}` 查询商品。写请求使用网关注册并登录的实验卖家 Token，截图不展示 Token 或密码。

### 三个阶段

| 阶段 | Compose 操作 | 运行实例 |
| --- | --- | --- |
| 单实例基线 | `docker compose up -d product-service`，停止 replica | `product-service` |
| 双实例运行 | `docker compose up -d --no-deps product-service-replica` | `product-service` + `product-service-replica` |
| 恢复并缩容 | 启动原实例并等待健康，再停止 replica | `product-service` |

### 组件对应关系

```text
Client
  │ http://127.0.0.1:8080/api/products
  ▼
gateway-service ── lb://product-service ──▶ Nacos（PERSONAL_GROUP）
                                                │
                       ┌────────────────────────┴────────────────────────┐
                       ▼                                                 ▼
              product-service                              product-service-replica
              原容器 / 当周 18081（现 8082）                       第二容器 / 无重复宿主机端口
                       └────────────────────────┬────────────────────────┘
                                                ▼
                         mysql-product / shangxiaotao_product / t_product
```

两个实例处理的是同一批商品记录，必须连接同一个**商品业务库**；若各用一份内存或本地文件，新实例无法读取扩容前数据。每增加一个应用实例都会建立自己的工作线程和数据库连接池，因此总连接数可能增加为接近原来的两倍，实际上限取决于连接池配置和并发量，数据库本身不会因应用扩容而自动扩容。

## 二、多实例配置

复用 [compose.yaml](../../../compose.yaml) 中已有的 `product-service` YAML 锚点：

- 两个 Compose 服务使用相同镜像、`DB_URL=jdbc:mysql://mysql-product:3306/shangxiaotao_product` 和注册配置。
- `spring.application.name=product-service` 保持一致，因此在 Nacos 中注册为同一服务的两个不同 IP 实例。
- 未设置固定 `container_name`，replica 使用 `ports: []`，避免重复宿主机端口；没有重复实例 ID。
- [gateway-service/application.yml](../../../services/gateway-service/src/main/resources/application.yml) 的目标为 `lb://product-service`，没有固定实例地址。

本次已有配置已经满足要求，因此没有为了增加代码量而修改商品业务代码。

```bash
# 单实例
docker compose up -d product-service
docker compose stop product-service-replica

# 扩为双实例并查看状态
docker compose up -d --no-deps product-service-replica
docker compose ps product-service product-service-replica

# 停止 / 恢复原实例；最后停止 replica 完成缩容
docker compose stop product-service
docker compose start product-service
docker compose stop product-service-replica
```

配置截图：

![扩容配置](screenshots/01-scaling-config.png)

双实例 Compose 状态：

![双实例 Compose 状态](screenshots/02-compose-two-instances.png)

Nacos 中同一服务的两个健康实例：

期末复验补图（非当周原图）。商品服务有两个健康实例，实际请求分配见下方访问日志。

![期末复验 Nacos 服务列表](screenshots/final-nacos.png)

![期末复验商品服务双实例详情](screenshots/final-nacos-detail.png)

## 三、扩容验证

验证脚本：[scripts/scaling-test.sh](../../../scripts/scaling-test.sh)。脚本所有业务读写都经过同一个网关，自动执行 Compose 启停、限制等待时间、核对 ID 与关键字段；不清空已有数据，关键检查失败返回非零退出码。

```bash
chmod +x scripts/scaling-test.sh
./scripts/scaling-test.sh
```

本次实际运行标识为 `SC179696679225301`，原容器 ID 为 `3a413410c62f`，实验卖家 ID 为 13。运行结果 **13 项通过、0 失败**。

| 阶段 | 实际结果 |
| --- | --- |
| 单实例基线 | 创建商品 **ID 17**，标题 `Week12-基线-SC179696679225301`，价格 88.88，卖家 13；读回字段一致 |
| 双实例运行 | 重复经网关查询 ID 17；访问日志确认原实例 64 次、第二实例 12 次，证明两个实例都实际处理了请求 |
| 停止原实例 | 停止 `3a413410c62f` 后仍能读取 ID 17；第二实例创建并读回商品 **ID 18**，标题 `Week12-剩余实例-SC179696679225301`，价格 66.66 |
| 恢复并缩容 | 原实例恢复健康后停止 replica；网关核对 ID 17、18 的标题、价格和卖家均保持一致 |

第二实例新记录的访问日志出现 2 次。最终 `docker compose ps product-service product-service-replica` 只剩原实例运行，replica 已停止。

![四阶段扩容验证](screenshots/04-scaling-verification.png)

![两个实例的访问日志](screenshots/05-instance-access-logs.png)

## 四、复盘说明

1. **新增实例能读扩容前数据的证据**：双实例阶段和停止原容器后，`GET /api/products/17` 始终返回同一标题、价格 88.88 和卖家 13；第二实例还能写入 ID 18，缩容后两条记录均存在。两个实例的 `DB_URL` 指向同一个 `mysql-product`，数据不依赖某个应用容器的生命周期。
2. **停止一个实例仍可服务的条件**：剩余实例必须已启动、健康并在 Nacos 注册；网关需完成服务列表刷新；共享 MySQL 和写接口依赖的 `user-service` 必须可用。本实验没有追求注册刷新期间的零中断，而是以就绪后的成功结果为准。
3. **数据库瓶颈的局限**：增加应用实例只能分担应用层计算和请求处理，不能自动增加 MySQL 的 CPU、内存、连接数或存储能力。数据库不可用或达到瓶颈时，两个应用实例仍会一起受影响，需要单独设计数据库扩容、复制或分片。
4. **发现刷新现象**：第二实例启动后的前三批查询中，其访问日志仍为 0，原实例继续处理请求；等待发现列表刷新后，第四批出现原实例 64 次、第二实例 12 次。停止原实例后也可能短暂转发到旧地址，因此脚本使用连续成功读取和有限重试，不将偶然的一次成功作为就绪依据。

仓库：<https://github.com/jjjiang77/microservices-practice-2423040225>
