package com.zjgsu.jby.notification.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 拓扑声明。
 *
 * <pre>
 * exchange: shangxiaotao.purchase (topic)
 * queue:    shangxiaotao.purchase.notification
 * routing:  purchase.completed
 * 死信:      shangxiaotao.purchase.dlx -> shangxiaotao.purchase.notification.dlq
 * </pre>
 */
@Configuration
public class RabbitConfig {

    public static final String PURCHASE_EXCHANGE = "shangxiaotao.purchase";
    public static final String PURCHASE_ROUTING_KEY = "purchase.completed";
    public static final String NOTIFICATION_QUEUE = "shangxiaotao.purchase.notification";
    public static final String PURCHASE_DLX = "shangxiaotao.purchase.dlx";
    public static final String NOTIFICATION_DLQ = "shangxiaotao.purchase.notification.dlq";
    public static final String DEAD_ROUTING_KEY = "purchase.completed.dead";

    @Bean
    public TopicExchange purchaseExchange() {
        return new TopicExchange(PURCHASE_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange purchaseDeadLetterExchange() {
        return new DirectExchange(PURCHASE_DLX, true, false);
    }

    @Bean
    public Queue purchaseNotificationQueue() {
        return QueueBuilder.durable(NOTIFICATION_QUEUE)
                .withArgument("x-dead-letter-exchange", PURCHASE_DLX)
                .withArgument("x-dead-letter-routing-key", DEAD_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue purchaseNotificationDeadLetterQueue() {
        return QueueBuilder.durable(NOTIFICATION_DLQ).build();
    }

    @Bean
    public Binding purchaseNotificationBinding() {
        return BindingBuilder.bind(purchaseNotificationQueue()).to(purchaseExchange()).with(PURCHASE_ROUTING_KEY);
    }

    @Bean
    public Binding purchaseDeadLetterBinding() {
        return BindingBuilder.bind(purchaseNotificationDeadLetterQueue()).to(purchaseDeadLetterExchange()).with(DEAD_ROUTING_KEY);
    }
}
