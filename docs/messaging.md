# 异步消息设计

## 一、业务场景

商小淘的购买流程原本是同步调用：`purchase-service` 调 `product-service` 完成下单后直接返回。交易成功后还需要通知买家、记录交易事件，这些动作不应阻塞购买响应。本周把“交易通知”拆成异步事件：

```text
买家 → gateway-service → purchase-service POST /api/purchases
     → Feign 调 product-service 预留、取消或确认收货
     → 沿用 purchase.completed 路由键发布三类事件到 RabbitMQ
     → notification-service 消费事件，生成站内通知
     → GET /api/notifications/{userId} 可查询到异步结果
```

## 二、事件定义

| 项目 | 值 |
| --- | --- |
| 事件名称 | `purchase.created`、`purchase.cancelled`、`purchase.completed` |
| 生产者服务 | `purchase-service` |
| 消费者服务 | `notification-service` |
| Exchange | `shangxiaotao.purchase`（topic，durable） |
| Routing Key | `purchase.completed` |
| Queue | `shangxiaotao.purchase.notification`（durable） |
| 死信 Exchange | `shangxiaotao.purchase.dlx` |
| 死信 Queue | `shangxiaotao.purchase.notification.dlq` |

监听器处理异常时交给 Spring AMQP 重试，耗尽后拒绝重新入队，由死信交换机转入死信队列。重试次数和死信回放未单独实测。

## 三、消息 JSON 示例

```json
{
  "eventId": "b2f1c1d0-6f4a-4a9e-9f1e-2f3a4b5c6d7e",
  "eventType": "purchase.completed",
  "productId": 12,
  "productTitle": "考研数学复习全书（九成新）",
  "buyerId": 2,
  "sellerId": 1,
  "price": 45.00,
  "orderId": 1,
  "status": "COMPLETED",
  "occurredAt": "2026-12-03T10:15:30.123456Z"
}
```

消息使用 `application/json` 内容类型，生产者直接用 Jackson 序列化，消费者按 JSON 解析，不依赖 Java 序列化和类名头。

## 四、代码位置

| 角色 | 文件 |
| --- | --- |
| 拓扑声明 | `services/purchase-service/src/main/java/com/zjgsu/jby/config/RabbitConfig.java`、`services/notification-service/src/main/java/com/zjgsu/jby/notification/config/RabbitConfig.java` |
| 生产者 | `services/purchase-service/src/main/java/com/zjgsu/jby/messaging/PurchaseEventPublisher.java` |
| 发送时机 | `services/purchase-service/src/main/java/com/zjgsu/jby/service/PurchaseService.java` |
| 消费者 | `services/notification-service/src/main/java/com/zjgsu/jby/notification/listener/PurchaseCompletedListener.java` |
| 通知存储与查询 | `services/notification-service/src/main/java/com/zjgsu/jby/notification/store/NotificationStore.java`、`controller/NotificationController.java` |

## 五、可靠性取舍

投递采用至少一次语义。Broker 确认后、删除待发记录前若进程退出，原事件会重发。多购买实例尚无行抢占或租约机制，不保证全局顺序。

- 购买服务在同一事务更新订单并写入 purchase_outbox。单个购买实例每轮结束后默认等待 1 秒，按 seq 取最多 50 条，收到 RabbitMQ ACK 且未退回才删除。失败时保留原 eventId 下轮重试，队首持续失败会阻塞后续事件。
- 消费者处理失败会重试并进入死信队列，可通过 RabbitMQ 管理界面观察。
- 通知写入 `mysql-notification:3306` 的 `shangxiaotao_notification.t_notification`。唯一键 `event_id` 防止同一事件重复入库，查询按用户返回最新 100 条。数据卷 `mysql-notification-data` 保留历史。
- 事件只包含交易必要字段，不携带学号、密码等敏感信息。
