# 第十周 · 配置管理与部署

本周把价格上限、信用分门槛、分页参数、JWT 有效期、购买开关等非敏感配置迁移到 Nacos Config，用 `dev` / `test` 两个命名空间隔离环境，并通过 `@RefreshScope` 验证运行期动态刷新。密码与密钥仍只走 `.env`。

## 一、配置中心

三个业务服务（user / product / purchase）引入 `spring-cloud-starter-alibaba-nacos-config`，在 `application.yml` 中按“共享配置 → 服务专属配置”的顺序导入：

```yaml
spring:
  config:
    import:
      - optional:nacos:shangxiaotao-common-${APP_ENV:dev}.yml?group=${NACOS_CONFIG_GROUP:SHANGXIAOTAO_GROUP}&refreshEnabled=true
      - optional:nacos:product-service-${APP_ENV:dev}.yml?group=${NACOS_CONFIG_GROUP:SHANGXIAOTAO_GROUP}&refreshEnabled=true
```

`optional:` 保证 Nacos 暂不可用时仍能按本地默认值启动。配置键与业务位置的对应关系：

| 配置键 | 使用位置 | 行为 |
|---|---|---|
| `shangxiaotao.product.max-price` | `ProductService.publish` | 价格上限，超出返回 422 |
| `shangxiaotao.product.min-credit-score` | 发布 / 购买校验 | 卖家、买家信用分门槛 |
| `shangxiaotao.product.page-size` | `ProductService.search` | 未传 `size` 时的默认分页 |
| `shangxiaotao.product.max-page-size` | 同上 | 单页条数上限 |
| `shangxiaotao.feature.purchase-enabled` | `PurchaseService.purchase` | 业务开关，关闭返回 503 |
| `shangxiaotao.security.jwt-ttl-seconds` | `JwtTokenService` | 新签发 Token 的有效期 |

每个服务暴露只读端点 `GET /actuator/appconfig`，返回环境名与当前生效值，便于核对：

```bash
curl -s http://127.0.0.1:18081/actuator/appconfig | jq
# {"service":"product-service","instance":"817d156dc521","env":"dev",
#  "pageSize":5,"maxPageSize":50,"maxPrice":2000.00,"minCreditScore":60}
```

配置导入见 [04-config-import.png](screenshots/04-config-import.png)，刷新代码见 [05-refresh-code.png](screenshots/05-refresh-code.png)。

## 二、多环境配置

命名空间与 Data ID（完整说明见 [docs/configuration.md](../../configuration.md)）：

| 命名空间 | 分组 | Data ID |
|---|---|---|
| dev（本地开发） | SHANGXIAOTAO_GROUP | shangxiaotao-common-dev.yml、user-service-dev.yml、product-service-dev.yml、purchase-service-dev.yml |
| test（自动测试/演示） | SHANGXIAOTAO_GROUP | shangxiaotao-common-test.yml、user-service-test.yml、product-service-test.yml、purchase-service-test.yml |

两套取值刻意不同，便于判断环境边界：

| 配置项 | dev | test |
|---|---|---|
| `shangxiaotao.env` | dev | test |
| `page-size` | 5 | 3 |
| `max-price` | 2000.00 | 3000.00 |
| `min-credit-score` | 60 | 80 |
| `purchase-enabled` | true | false |
| `jwt-ttl-seconds` | 1800 | 600 |

切换环境不改代码与镜像，只换环境变量：

```bash
APP_ENV=test NACOS_CONFIG_NAMESPACE=test docker compose up -d --build
```

Compose 中三个业务服务均注入 `APP_ENV`、`NACOS_CONFIG_NAMESPACE`、`NACOS_CONFIG_GROUP`，默认指向 dev。

## 三、动态配置验证

验证脚本 [`scripts/config-test.sh`](../../../scripts/config-test.sh) 会登录 Nacos、创建 dev/test 命名空间、发布两套配置、校验服务读取，并做两次动态变更：

1. `page-size` 5 → 2：`/actuator/appconfig` 与 `GET /api/products` 的 `size` 同步变化，再改回 5；
2. 购买开关 `true` → `false`：`POST /api/purchases` 由 404（商品不存在基线）变为 503（功能关闭），再改回 `true`。

运行与实测输出：

```bash
./scripts/config-test.sh
```

```text
== Week10 配置中心验证 ==
Nacos: http://127.0.0.1:8848  Namespace: dev/test  Group: SHANGXIAOTAO_GROUP
PASS  Nacos 登录成功
PASS  命名空间 dev / test 就绪
PASS  已发布 dev / test 各 4 个 Data ID
PASS  product-service 读到 dev 配置（pageSize=5）
PASS  purchase-service 读到开关配置（purchaseEnabled=true）
PASS  user-service 读到 dev 配置（jwtTtlSeconds=1800）
PASS  动态刷新生效：pageSize 5 -> 2（列表 size=2）
PASS  动态业务开关生效：购买接口 404 -> 503（商品不存在基线为 404）
== 结果: 8 项, 0 失败 ==
```

手工观察分页大小变化：

```text
== 修改前：Nacos product-service-dev.yml  page-size=5 ==
{"service":"product-service","env":"dev","pageSize":5}
{"page":0,"size":5,"totalElements":5}

== 在 Nacos 把 page-size 改为 8（不重启、不重新打包）==
{"service":"product-service","env":"dev","pageSize":8}
{"page":0,"size":8,"totalElements":5}
```

整个过程没有重启进程或重新构建镜像。截图见 [02-config-test.png](screenshots/02-config-test.png) 与 [03-dynamic-refresh.png](screenshots/03-dynamic-refresh.png)。

## 四、安全配置

- Nacos 只保存非敏感项：价格、门槛、分页、开关、日志级别、Token 有效期。
- 数据库口令、`MYSQL_ROOT_PASSWORD`、`JWT_SECRET`、`GATEWAY_INTERNAL_SECRET`、`NACOS_*` 只通过 `.env` 注入；`.env` 已在 `.gitignore` 中。
- 仓库只提供 [.env.example](../../../.env.example) 占位符；README 的“配置中心”一节说明本地复制与填写方式：`cp .env.example .env` 后填入真实值，`APP_ENV` / `NACOS_CONFIG_NAMESPACE` 控制环境。
- `/actuator/appconfig` 只返回环境名、数值与布尔开关，不返回密钥。

## 附：本周改动

| 文件 | 说明 |
|---|---|
| `services/*/pom.xml` | 引入 `spring-cloud-starter-alibaba-nacos-config` |
| `services/*/src/main/resources/application.yml` | `spring.config.import` 导入共享与专属配置，暴露 `appconfig` 端点 |
| `services/*/.../config/AppSettings.java` | `@RefreshScope` 配置 Bean |
| `services/*/.../config/AppConfigEndpoint.java` | 只读配置端点 |
| `services/product-service` | 价格上限、信用分门槛、分页参数改为读配置 |
| `services/purchase-service` | 购买业务开关改为读配置 |
| `services/user-service` | JWT 有效期改为读配置 |
| `compose.yaml` | 注入 `APP_ENV` / 配置命名空间 / 分组；Nacos 健康检查 |
| `scripts/config-test.sh` | 配置发布、读取与动态刷新验证 |
| `docs/configuration.md` | Data ID、环境边界、验证与排查 |
