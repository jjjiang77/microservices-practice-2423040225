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
 * 购买完成事件发布器。购买成功后异步通知下游，不阻塞购买响应。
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

    public void publishPurchaseCompleted(Long productId, Long buyerId, Map<String, Object> product) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("eventType", "purchase.completed");
        event.put("productId", productId);
        event.put("productTitle", product.getOrDefault("title", ""));
        event.put("buyerId", buyerId);
        event.put("sellerId", asLong(product.get("sellerId")));
        event.put("price", product.get("price"));
        event.put("status", product.getOrDefault("status", "SOLD"));
        event.put("occurredAt", Instant.now().toString());

        String json = objectMapper.writeValueAsString(event);
        rabbitTemplate.send(exchange, routingKey, MessageBuilder
                .withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .build());
        log.info("发送 purchase.completed 事件: productId={}, buyerId={}, sellerId={}",
                productId, buyerId, event.get("sellerId"));
    }

    private Long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }
}
