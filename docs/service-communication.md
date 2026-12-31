# 商小淘服务通信

![交易流程](images/service-flow.png)

```mermaid
sequenceDiagram
    participant B as 买家
    participant P as purchase-service
    participant G as product-service 实例
    participant U as user-service
    participant A as gateway-service
    participant Q as RabbitMQ
    B->>A: POST /api/purchases
    A->>P: 验签后转发 POST /api/purchases
    P->>G: GET 商品快照
    P->>P: 保存 CREATING 订单
    P->>G: OpenFeign POST /api/products/{id}/purchase
    G->>U: OpenFeign GET /api/users/{buyerId}
    G->>G: 校验商品状态并更新商品库
    G-->>P: 商品状态 RESERVED
    P->>P: 同一事务更新订单并写入 Outbox
    P-->>A: 返回结果
    A-->>B: 订单详情
    P->>Q: 后台任务投递 purchase.created
    Q-->>P: 已确认且未退回，删除待发记录
```

购买服务从请求体接收 productId，从可信网关头获取买家编号，商品服务维护商品状态。OpenFeign 以 `product-service` 为服务名，经 Spring Cloud LoadBalancer 选择实例。商品服务也使用 OpenFeign 按服务名调用 user-service，携带内部鉴权请求头，两条同步服务间链路均使用 Nacos 服务发现与 Spring Cloud LoadBalancer。两个商品实例共享商品库，只有主实例映射宿主机端口 8082，两个容器都监听 8082。

购买请求设置 3 秒连接超时与 5 秒读超时，商品服务不可用时返回 HTTP 503。写操作超时后，商品可能已更新但响应未送达。查询 GET /api/purchases（卖家加 ?selling=true），双方可查 GET /api/purchases/{id}。只有买家能 POST 同一路径下的 confirm、cancel 或 retry。

确认走 CONFIRMING → COMPLETED，商品变 SOLD。取消走 CANCELLING → CANCELLED，商品回到 ON_SALE。三个中间状态均可在订单详情重试，商品服务按订单号和目标状态识别重复请求。若读取快照就失败，未创建订单，可重新下单。
