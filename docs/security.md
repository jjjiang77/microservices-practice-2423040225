# 认证与授权

本周在原有服务拆分基础上加入统一入口与 JWT 认证。网关负责“谁能进来”，用户服务负责“你是谁”，下游服务只接受网关转发或带内部密钥的调用。

## 一、认证流程

```text
1. 客户端 POST /api/auth/login  {studentId, password}
2. gateway-service 命中公开路径，直接转发到 user-service
3. user-service 读取 t_user.password_hash，用 BCrypt 校验密码
4. 校验通过后签发 HS256 JWT：sub=学号, uid, role, iat, exp
5. 客户端访问业务接口时携带 Authorization: Bearer <token>
6. gateway-service 删除客户端自带的身份头 → 验签 → 校验角色
7. 验签通过后注入 X-User-Id / X-User-Role / X-Gateway-Secret 并转发
8. user-service 的 GatewayGuardFilter 校验内部密钥，管理端再校验角色
```

失败语义：

| 情况 | 返回 |
| --- | --- |
| 未携带 Token 访问受保护接口 | 401 `UNAUTHORIZED` |
| Token 格式错误、签名不符、已过期 | 401 `INVALID_TOKEN` |
| 非 ADMIN 访问 `/api/admin/**` | 403 `ACCESS_DENIED` |
| 学号不存在或密码错误 | 401 `INVALID_CREDENTIALS` |
| 绕过网关直连下游受保护接口 | 401 `UNTRUSTED_REQUEST` |

## 二、角色与权限

系统保留两种角色（`UserRole`）：

| 角色 | 可访问接口 | 说明 |
| --- | --- | --- |
| 匿名 | `POST /api/auth/login`、`POST /api/users`、`GET /actuator/health` | 登录、注册、健康检查 |
| STUDENT | `GET /api/users/**`、`/api/products/**`、`/api/purchases/**` | 日常买卖，另可查询本人通知 |
| ADMIN | 上述接口及用户管理、通知列表和汇总 | 个人通知路径仍限本人 |

JWT 中的 `role` 是唯一可信来源；网关不会读取客户端传入的 `X-User-Role`。

通知服务的 [GatewayGuardFilter](../services/notification-service/src/main/java/com/zjgsu/jby/notification/config/GatewayGuardFilter.java) 统一验证网关来源。除 GET 请求的 `/actuator/health`、`/actuator/info`、`/actuator/prometheus` 外，所有路径均需通过校验。过滤器用 `MessageDigest.isEqual` 比较 UTF-8 字节，缺少或不匹配时返回 403。个人查询使用网关传递的用户编号，全量和汇总要求 ADMIN 角色。角色与用户编号由网关从已验证的令牌中提取。

退出登录仅清除浏览器 sessionStorage，令牌仍按 exp 到期。HS256 使用共享密钥，网关和用户服务均需保护该密钥。后续可采用非对称签名，将签发私钥仅保留在用户服务。

## 三、网关路由表

| 路由 id | 断言 | 目标 | 鉴权 |
| --- | --- | --- | --- |
| user-service | `/api/users/**,/api/auth/**,/api/admin/**` | `lb://user-service` | 按路径区分公开/登录/管理员 |
| product-service | `/api/products/**` | `lb://product-service` | 需登录 |
| notification-service | `/api/notifications/**` | `lb://notification-service` | 本人或管理员，按接口区分 |
| purchase-service | `/api/purchases/**` | `lb://purchase-service` | 需登录 |

网关本机端口 18088，健康检查 `GET /actuator/health`。业务服务仅绑定 `127.0.0.1` 供调试，对外只暴露网关。

## 四、身份头防伪

- 网关在路由前删除 `X-User-Id`、`X-User-Role`、`X-Gateway-Secret`，无论原请求是否携带。
- 只有 JWT 验签通过后才重新写入这三个头，值来自 Token 声明与服务端配置。
- `X-Gateway-Secret` 由 `GATEWAY_INTERNAL_SECRET` 注入，网关、用户服务、商品服务三方一致。
- 下游服务不得把身份头当作可选提示：用户服务对非公开接口强制校验内部密钥。

## 五、下游防绕过

1. **内部密钥**：`GatewayGuardFilter` 拦截所有非公开请求，`X-Gateway-Secret` 缺失或不匹配即 401。
2. **服务间调用**：商品服务 `UserClient` 调用 `GET /api/users/{id}` 时同样携带该密钥，不依赖公网入口。
3. **端口收敛**：Compose 只把网关发布到宿主机；用户、商品、购买服务均为 `127.0.0.1` 绑定，生产部署不映射。
4. **角色二次校验**：管理端接口在网关校验一次，在用户服务再按 `X-User-Role` 校验一次，避免单点失效。

## 六、密码与密钥

- 注册接口 `POST /api/users` 必填 `password`（8-64 位）。
- 使用 `BCryptPasswordEncoder(10)`，每次加盐；数据库列 `password_hash VARCHAR(100)`。
- 业务表只保存密码哈希。课程种子账号的测试口令公开，仅供本机使用。
- `JWT_SECRET` 至少 32 字符随机值，可用 `openssl rand -base64 32` 生成；`gateway-service` 与 `user-service` 必须一致。
- `.env` 已被 `.gitignore` 忽略，`.env.example` 只保留占位符。

## 七、测试账号

| 学号 | 密码 | 角色 |
| --- | --- | --- |
| 2423040225 | Student@123 | STUDENT |
| 2423040999 | Student@123 | STUDENT |
| 2423040001 | Student@123 | STUDENT（低信用） |
| admin | Admin@123 | ADMIN |

账号来自 `database/user/02-seed.sql`，只在用户库的空数据卷首次初始化时导入。

## 八、迁移与限制

- 新的 `mysql-user-data` 卷在首次初始化时已包含 `password_hash` 列；旧的 `mysql-data` 卷不再挂载，也不会自动补列，如要恢复旧数据需手动执行：

  ```sql
  ALTER TABLE shangxiaotao_user.t_user
      ADD COLUMN password_hash VARCHAR(100) NULL AFTER role;
  ```

- 从旧库迁移的用户没有密码哈希，登录会返回 401，需要重新注册或由管理员重置。
- 当前 Token 为无状态 JWT，未实现刷新与吊销；登出由客户端删除 Token 完成。
- 暂未接入 Spring Security 的完整过滤链，仅使用其 `spring-security-crypto` 做密码哈希，鉴权集中在网关。

## 订单身份

网关移除外部 X-Order-Key 和身份头，验签后写入 X-User-Id 与 X-Gateway-Secret。购买服务核对内部密钥，仅使用网关用户编号。列表按买方或卖方筛选，详情只给交易双方，确认、取消和重试仅限买家。商品服务的预留和交割接口要求 Feign 携带 X-Order-Key。发布、上架和下架必须使用卖家本人的身份。
