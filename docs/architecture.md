# 商小淘系统架构

当前应用由 [根 POM](../pom.xml) 聚合构建，五个模块位于 [services](../services)。[单体版](../monolith) 和 [课程作业](homework) 保留供查阅，不参与当前构建。

![系统架构](images/architecture.png)

| 模块 | 本机端口 | 职责 |
|---|---|---|
| gateway-service | 18088 | 提供前端静态资源，校验 JWT，按服务名路由 |
| user-service | 8081 | 注册、登录、信用查询 |
| product-service | 8082 | 发布、审核、预留、售出。副本仅在容器网络内访问 |
| purchase-service | 8083 | 维护订单状态、处理重试、投递交易事件 |
| notification-service | 8084 | 消费事件、去重并查询站内通知 |

商品双实例共享商品库，用行锁协调同一商品的并发预留。购买服务在远程调用超时时保留可恢复的订单状态。交易结果与待发事件使用同一个本地事务，通知服务按事件编号去重。详见[交易时序](service-communication.md)、[消息可靠性](messaging.md)和[分库设计](database.md)。

可选监控环境中，Prometheus 采集网关和五个业务实例，Grafana 展示指标，Zipkin 记录调用链。参见[部署说明](deployment.md)和[接口文档](api.md)。

![监控与持续集成](images/observability.png)
