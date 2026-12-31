# 商小淘交易 API

本机网关为 `http://127.0.0.1:18088/api`。请求体使用 JSON。仅注册和登录允许匿名调用，其余请求携带 `Authorization: Bearer <accessToken>`。网关从 JWT 提取用户编号。

| 方法与路径 | 输入或用途 | 成功结果 |
|---|---|---|
| POST /users | studentId、nickname、password（至少 8 位） | 创建用户 |
| POST /auth/login | studentId、password | accessToken、userId 等 |
| GET /users/{id} | 用户编号 | 用户信息 |
| POST /products | title、price、category、conditionLevel、sellerId | 商品及 id |
| GET /products、GET /products/{id} | 浏览列表或详情 | 商品列表或单个商品 |
| POST /products/{id}/approve、POST /products/{id}/off-shelf | 卖家审核上架或下架 | 更新后的商品 |
| POST /purchases | `{"productId":42}` | 订单状态 PENDING_HANDOVER |
| GET /purchases | 默认买入，添加 ?selling=true 查询卖出 | 订单列表 |
| GET /purchases/{id} | 买家或卖家查询 | 订单详情 |
| POST /purchases/{id}/confirm | 买家确认收货 | COMPLETED |
| POST /purchases/{id}/cancel | 买家取消 | CANCELLED |
| POST /purchases/{id}/retry | 重试原方向，适用于 CREATING、CONFIRMING、CANCELLING | 更新后的订单 |
| GET /notifications/{userId} | 仅本人可查，路径编号须与登录身份一致 | 最近 100 条通知 |
| GET /notifications | 仅 ADMIN | 每位用户最近 100 条通知 |
| GET /notifications/summary | 仅 ADMIN | 上述列表的记录数与实际事件类型 |

> **管理员查询的规模限制**：每位用户最多 100 条，整次请求没有总量上限。若 1,000 位用户各有至少 100 条通知，列表最多返回 10 万条。汇总接口也会先在应用内加载这批记录，`total` 仅统计这个窗口内的通知。当前实现适合课程小规模数据。扩大规模前应为列表增加全局页大小上限和基于稳定排序键的游标分页，汇总改用数据库聚合。

## 下单示例

将 TOKEN 设为买家登录返回的 accessToken，商品编号替换为另一位卖家的在售商品。以下示例只展示部分响应字段。

```bash
curl -fsS http://127.0.0.1:18088/api/purchases \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"productId":42}' | jq '{id,productId,status}'
```

```json
{"id":101,"productId":42,"status":"PENDING_HANDOVER"}
```

401 时重新登录，403 时检查操作身份，409 时刷新商品与订单状态。503 时先查订单列表，已有中间状态订单就重试该订单，避免重复下单。

[端到端脚本](../scripts/e2e-test.sh) 提供从注册、发布到确认和通知查询的完整示例。运行会写入测试用户及交易记录。
