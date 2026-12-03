# 第十一周 · 异步消息

本周在商小淘购买流程中引入 RabbitMQ，用 `purchase.completed` 领域事件解耦交易通知。完整设计见 [异步消息设计](../../messaging.md)。

```text
purchase-service ──purchase.completed──▶ shangxiaotao.purchase (topic)
                                             │ routing key: purchase.completed
                                             ▼
                              shangxiaotao.purchase.notification
                                             │
                                             ▼
                                  notification-service
                                             │
                                             ▼
                         GET /api/notifications/{userId}
```

## 一、设计领域事件

事件：`purchase.completed`，生产者为 `purchase-service`，消费者为 `notification-service`。Exchange 使用 topic 类型的 `shangxiaotao.purchase`，队列 `shangxiaotao.purchase.notification`，routing key 为 `purchase.completed`。

消息 JSON 示例：

```json
{
  "eventId": "b2f1c1d0-6f4a-4a9e-9f1e-2f3a4b5c6d7e",
  "eventType": "purchase.completed",
  "productId": 12,
  "productTitle": "考研数学复习全书（九成新）",
  "buyerId": 2,
  "sellerId": 1,
  "price": 45.00,
  "status": "SOLD",
  "occurredAt": "2026-12-03T10:15:30.123456Z"
}
```

选择理由：交易通知允许最终一致，买家不需要等待通知落库；商品服务仍是购买结果的唯一事实来源，事件只承载已成功交易的快照。

代码位置与 JSON 说明见 [docs/messaging.md](../../messaging.md)。

![事件定义与生产者代码](screenshots/01-domain-event-code.png)

## 二、集成 RabbitMQ

`compose.yaml` 增加 `rabbitmq:4.3.6-management`，管理界面绑定 `127.0.0.1:15672`，并新增消费者服务 `notification-service`（8084）。购买服务通过 `RabbitTemplate` 发送 JSON 消息，消费者通过 `@RabbitListener` 接收。

失败处理：

- 生产者发送异常只记录日志，不回滚已完成的购买。
- 消费者重试 3 次（1s、2s、4s），仍失败则拒绝入队，进入死信队列 `shangxiaotao.purchase.notification.dlq`。
- 消费者解析失败会打印完整 payload 和异常栈，便于排查。

运行命令：

```bash
cp .env.example .env    # 填写 RABBITMQ_USERNAME / RABBITMQ_PASSWORD 等
docker compose up -d --build
docker compose ps
curl -s http://127.0.0.1:8084/actuator/health
```

![RabbitMQ 队列](screenshots/02-rabbitmq-queue.png)

## 三、可观察证据

三类证据均已采集：

1. RabbitMQ 管理界面队列：`shangxiaotao.purchase.notification` 的消费者数和消息数。
2. 服务日志：购买服务打印“发送 purchase.completed 事件”，通知服务打印“消费 purchase.completed”。
3. 异步业务结果：购买完成后查询 `GET /api/notifications/{buyerId}` 返回交易通知。

```bash
docker compose logs purchase-service | grep 'purchase.completed'
docker compose logs notification-service | grep 'purchase.completed'
curl -s http://127.0.0.1:8084/api/notifications/2 | jq
```

![服务日志](screenshots/03-service-logs.png)

![通知接口结果](screenshots/04-notification-api.png)

## 四、测试

新增 [`scripts/message-test.sh`](../../../scripts/message-test.sh)：创建卖家和买家、发布并审核商品、发起购买、轮询通知接口，验证消息链路完整。

```bash
chmod +x scripts/message-test.sh
./scripts/message-test.sh
```

脚本覆盖：

| 步骤 | 断言 |
| --- | --- |
| 创建买卖双方 | 注册成功并返回 id |
| 发布并审核商品 | 商品状态变为 ON_SALE |
| 发起购买 | 返回 `SOLD` |
| 轮询通知 | 15 秒内出现对应 productId 的 `PURCHASE_COMPLETED` 通知 |
| RabbitMQ 队列 | 队列存在且消费者数 ≥ 1 |

全部通过时退出码为 0。

![消息链路测试](screenshots/05-message-test.png)

## 五、测试账号

| 学号 | 密码 | 角色 |
| --- | --- | --- |
| 2423040225 | Student@123 | STUDENT |
| 2423040999 | Student@123 | STUDENT |
| admin | Admin@123 | ADMIN |

仓库链接：<https://github.com/jjjiang77/microservices-practice-2423040225>
