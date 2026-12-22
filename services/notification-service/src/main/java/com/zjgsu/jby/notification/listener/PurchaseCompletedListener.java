package com.zjgsu.jby.notification.listener;

import com.zjgsu.jby.notification.config.RabbitConfig;
import com.zjgsu.jby.notification.store.NotificationStore;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 购买完成事件消费者：把消息转换为站内通知。
 *
 * <p>消息处理失败时抛出异常，Spring AMQP 按配置重试 3 次；
 * 仍失败则拒绝入队，消息进入死信队列 {@code shangxiaotao.purchase.notification.dlq}。</p>
 */
@Component
public class PurchaseCompletedListener {

    private static final Logger log = LoggerFactory.getLogger(PurchaseCompletedListener.class);

    private final NotificationStore store;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PurchaseCompletedListener(NotificationStore store) {
        this.store = store;
    }

    @RabbitListener(queues = RabbitConfig.NOTIFICATION_QUEUE)
    public void onPurchaseCompleted(Message message) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        try {
            JsonNode event = objectMapper.readTree(body);
            long buyerId = event.path("buyerId").asLong(0);
            if (buyerId <= 0) {
                throw new IllegalArgumentException("事件缺少 buyerId");
            }
            String title = event.path("productTitle").asString("商品");
            Map<String, Object> notification = new LinkedHashMap<>();
            notification.put("notificationId", UUID.randomUUID().toString());
            String status = event.path("status").asString("COMPLETED");
            notification.put("orderId", event.path("orderId").asLong());
            notification.put("type", "PURCHASE_" + status);
            notification.put("eventId", event.path("eventId").asString(""));
            notification.put("productId", event.path("productId").asLong());
            notification.put("productTitle", title);
            notification.put("buyerId", buyerId);
            notification.put("sellerId", event.path("sellerId").asLong());
            notification.put("price", event.path("price").asDouble());
            notification.put("message", "《" + title + "》" + switch (status) {
                case "PENDING_HANDOVER" -> "已预留，请约定校内面交";
                case "CANCELLED" -> "已取消，商品重新在售";
                default -> "已确认收货，交易完成";
            });
            notification.put("createdAt", Instant.now().toString());
            store.add(buyerId, notification);

            log.info("消费订单事件: eventId={}, productId={}, buyerId={}, sellerId={}",
                    notification.get("eventId"), notification.get("productId"), buyerId,
                    notification.get("sellerId"));
        } catch (RuntimeException ex) {
            // 记录错误后抛出，由 Spring AMQP 重试；最终进入死信队列，避免消息静默丢失。
            log.error("处理 purchase.completed 失败, payload={}", body, ex);
            throw ex;
        }
    }
}
