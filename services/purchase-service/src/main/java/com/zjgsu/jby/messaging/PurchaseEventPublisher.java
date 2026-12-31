package com.zjgsu.jby.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 订单事件发布器。购买成功后异步通知下游，不阻塞购买响应。
 */
@Component
@EnableScheduling
public class PurchaseEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(PurchaseEventPublisher.class);

    private final JdbcTemplate db;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String exchange;
    private final String routingKey;

    public PurchaseEventPublisher(
            JdbcTemplate db, RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.purchase-exchange:shangxiaotao.purchase}") String exchange,
            @Value("${app.messaging.purchase-routing-key:purchase.completed}") String routingKey) {
        this.db = db;
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
        this.routingKey = routingKey;
    }

    @Transactional
    public void complete(com.zjgsu.jby.service.PurchaseService.Order order, String stage, String status) {
        if (db.update("UPDATE t_order SET status=? WHERE id=? AND status=?", status, order.id(), stage) != 1) return;
        String type = switch (status) {
            case "PENDING_HANDOVER" -> "purchase.created";
            case "CANCELLED" -> "purchase.cancelled";
            default -> "purchase.completed";
        };
        var event = Map.of("eventId", UUID.randomUUID().toString(), "eventType", type,
                "orderId", order.id(), "productId", order.productId(), "productTitle", order.title(),
                "buyerId", order.buyerId(), "sellerId", order.sellerId(), "price", order.price(),
                "status", status, "occurredAt", Instant.now().toString());
        db.update("INSERT INTO purchase_outbox(event_id,payload) VALUES (?,?)",
                event.get("eventId"), objectMapper.writeValueAsString(event));
    }

    private record Pending(String id, String payload) {}

    // 只在收到确认且没有退回时删除。崩溃重投沿用原 eventId，由通知库去重。
    @Scheduled(fixedDelayString = "${app.outbox.delay-ms:1000}")
    public void relay() {
        var batch = db.query("SELECT event_id,payload FROM purchase_outbox ORDER BY seq LIMIT 50",
                (rs, i) -> new Pending(rs.getString(1), rs.getString(2)));
        for (var row : batch) {
            var confirmation = new CorrelationData();
            try {
                var message = MessageBuilder.withBody(row.payload().getBytes(StandardCharsets.UTF_8))
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON).setMessageId(row.id()).build();
                rabbitTemplate.send(exchange, routingKey, message, confirmation);
                var ack = confirmation.getFuture().get(5, TimeUnit.SECONDS);
                if (!ack.isAck() || confirmation.getReturned() != null) {
                    log.warn("订单事件未确认或无路由，保留重试 {}", row.id());
                    return;
                }
                db.update("DELETE FROM purchase_outbox WHERE event_id=?", row.id());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("订单事件 {} 待重试 {}", row.id(), e.toString());
                return;
            }
        }
    }
}
