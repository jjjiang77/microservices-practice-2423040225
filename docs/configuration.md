# 配置管理（Nacos Config）

第十周把价格上限、信用分门槛、分页参数、JWT 有效期、购买开关等非敏感配置从代码与镜像中迁出，统一由 Nacos Config 下发；`dev` 与 `test` 用独立命名空间隔离，配置变更通过 `@RefreshScope` 在运行期生效。密码、`JWT_SECRET`、数据库口令仍然只走环境变量。

## 一、接入方式

三个业务服务（user / product / purchase）引入：

```xml
<dependency>
  <groupId>com.alibaba.cloud</groupId>
  <artifactId>spring-cloud-starter-alibaba-nacos-config</artifactId>
</dependency>
```

`application.yml` 用 `spring.config.import` 声明两个 Data ID，顺序即优先级：

```yaml
spring:
  config:
    import:
      - optional:nacos:shangxiaotao-common-${APP_ENV:dev}.yml?group=${NACOS_CONFIG_GROUP:SHANGXIAOTAO_GROUP}&refreshEnabled=true
      - optional:nacos:product-service-${APP_ENV:dev}.yml?group=${NACOS_CONFIG_GROUP:SHANGXIAOTAO_GROUP}&refreshEnabled=true
  cloud:
    nacos:
      config:
        server-addr: ${NACOS_SERVER_ADDR:localhost:8848}
        namespace: ${NACOS_CONFIG_NAMESPACE:dev}
        group: ${NACOS_CONFIG_GROUP:SHANGXIAOTAO_GROUP}
        refresh-enabled: true
```

- `optional:` 表示 Nacos 不可用时仍按本地默认值启动，不影响已有环境。
- 共享配置在前、服务专属配置在后，同名键以服务专属配置为准。
- `APP_ENV`、`NACOS_CONFIG_NAMESPACE`、`NACOS_CONFIG_GROUP` 由 `.env` / Compose 注入。

## 二、命名空间与 Data ID

| 命名空间 | 命名空间 ID | 分组 | Data ID | 用途 |
|---|---|---|---|---|
| 本地开发 | dev | SHANGXIAOTAO_GROUP | shangxiaotao-common-dev.yml | 环境名、价格上限、信用分门槛、分页上限、购买开关 |
| 本地开发 | dev | SHANGXIAOTAO_GROUP | user-service-dev.yml | JWT 有效期（秒） |
| 本地开发 | dev | SHANGXIAOTAO_GROUP | product-service-dev.yml | 商品列表默认分页大小 |
| 本地开发 | dev | SHANGXIAOTAO_GROUP | purchase-service-dev.yml | 购买服务日志级别 |
| 自动测试/演示 | test | SHANGXIAOTAO_GROUP | shangxiaotao-common-test.yml | test 环境共享配置，取值与 dev 不同 |
| 自动测试/演示 | test | SHANGXIAOTAO_GROUP | user-service-test.yml | test 环境 JWT 有效期 |
| 自动测试/演示 | test | SHANGXIAOTAO_GROUP | product-service-test.yml | test 环境默认分页大小 |
| 自动测试/演示 | test | SHANGXIAOTAO_GROUP | purchase-service-test.yml | test 环境日志级别 |

dev 与 test 的差异（用于说明边界）：

| 配置项 | dev | test |
|---|---|---|
| `shangxiaotao.env` | dev | test |
| `shangxiaotao.product.page-size` | 5 | 3 |
| `shangxiaotao.product.max-price` | 2000.00 | 3000.00 |
| `shangxiaotao.product.min-credit-score` | 60 | 80 |
| `shangxiaotao.feature.purchase-enabled` | true | false |
| `shangxiaotao.security.jwt-ttl-seconds` | 1800 | 600 |

切换环境 = 改两个环境变量，镜像与代码不变：

```bash
APP_ENV=test NACOS_CONFIG_NAMESPACE=test docker compose up -d --build
```

## 三、配置项落到业务

| 配置键 | 使用位置 | 行为 |
|---|---|---|
| `shangxiaotao.product.max-price` | `ProductService.publish` | 发布价格上限，超出返回 422 |
| `shangxiaotao.product.min-credit-score` | 发布与购买校验 | 卖家/买家信用分门槛 |
| `shangxiaotao.product.page-size` | `ProductService.search` | 未传 `size` 时的默认分页大小 |
| `shangxiaotao.product.max-page-size` | 同上 | 单页条数上限 |
| `shangxiaotao.feature.purchase-enabled` | `PurchaseService.purchase` | 业务开关，关闭时返回 503 |
| `shangxiaotao.security.jwt-ttl-seconds` | `JwtTokenService` | 新签发 Token 的有效期 |
| `logging.level.*` | 各服务 | 日志级别 |

读取这些值的 `AppSettings` 带 `@RefreshScope`，Nacos 推送变更后 Bean 重建，无需重启或重新打包。

## 四、可观察证据

每个服务暴露只读端点（只含非敏感字段）：

```bash
curl -s http://127.0.0.1:8082/actuator/appconfig | jq
curl -s http://127.0.0.1:8083/actuator/appconfig | jq
curl -s http://127.0.0.1:8081/actuator/appconfig | jq
```

返回示例：

```json
{
  "service": "product-service",
  "instance": "a1b2c3d4e5f6",
  "env": "dev",
  "pageSize": 5,
  "maxPageSize": 50,
  "maxPrice": 2000.00,
  "minCreditScore": 60
}
```

## 五、运行与验证

```bash
./scripts/config-test.sh
```

脚本依次完成：

1. 用 `.env` 中的 Nacos 账号登录，确保 `dev`、`test` 命名空间存在；
2. 发布 dev / test 各 4 个 Data ID；
3. 校验三个服务的 `/actuator/appconfig` 与 dev 配置一致；
4. 把 `page-size` 从 5 改为 2，校验端点与 `GET /api/products` 同步变化，再改回 5；
5. 把购买开关改为 `false`，校验 `POST /api/purchases` 由 404（商品不存在）变为 503（功能关闭），再改回 `true`。

脚本可重复执行，退出码 0 表示全部通过。

## 六、安全配置

- Nacos 中只放非敏感配置：价格、门槛、分页、开关、日志级别、Token 有效期。
- 数据库密码、`JWT_SECRET`、`GATEWAY_INTERNAL_SECRET`、`NACOS_*` 认证信息只通过 `.env` 注入，`.env` 已被 `.gitignore` 忽略。
- 仓库只保留 `.env.example` 占位符；首次使用 scripts/init-env.py 生成本地配置。
- `/actuator/appconfig` 只返回环境名、数值与布尔开关，不返回任何密钥。

## 七、常见问题

| 现象 | 检查 |
|---|---|
| 服务启动日志提示没有拉到配置 | `APP_ENV` 与 `NACOS_CONFIG_NAMESPACE` 是否匹配；Data ID 是否已发布 |
| `/actuator/appconfig` 404 | `management.endpoints.web.exposure.include` 是否包含 `appconfig` |
| 改了 Nacos 但值不变 | 是否使用 `@RefreshScope`；`refreshEnabled=true`；脚本是否等够刷新时间 |
| 配置改动后接口行为异常 | 检查是否误把测试值发布到 dev 命名空间，确认当前 `APP_ENV` |
