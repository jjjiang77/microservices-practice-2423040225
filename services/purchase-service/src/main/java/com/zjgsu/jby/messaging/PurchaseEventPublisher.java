package com.zjgsu.jby.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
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
public class PurchaseEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(PurchaseEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String exchange;
    private final String routingKey;

    public PurchaseEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.purchase-exchange:shangxiaotao.purchase}") String exchange,
            @Value("${app.messaging.purchase-routing-key:purchase.completed}") String routingKey) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
        this.routingKey = routingKey;
    }

    public void publish(com.zjgsu.jby.service.PurchaseService.Order order, String status) {
        String type = switch (status) {
            case "PENDING_HANDOVER" -> "purchase.created";
            case "CANCELLED" -> "purchase.cancelled";
            default -> "purchase.completed";
        };
        var event = Map.of("eventId", UUID.randomUUID().toString(), "eventType", type,
                "orderId", order.id(), "productId", order.productId(), "productTitle", order.title(),
                "buyerId", order.buyerId(), "sellerId", order.sellerId(), "price", order.price(),
                "status", status, "occurredAt", Instant.now().toString());
        rabbitTemplate.send(exchange, routingKey, MessageBuilder
                .withBody(objectMapper.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build());
        log.info("发送 {} 订单 {}", type, order.id());
    }
}
