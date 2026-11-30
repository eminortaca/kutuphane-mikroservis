package com.kutuphane.notificationservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;

import static org.junit.jupiter.api.Assertions.*;

class RabbitMqConfigTest {

    private final RabbitMqConfig config = new RabbitMqConfig();

    @Test
    void notificationQueue_shouldConfigureDeadLetterExchangeAndRoutingKey() {
        Queue queue = config.notificationQueue();

        assertEquals(RabbitMqConfig.NOTIFICATION_QUEUE, queue.getName());
        assertTrue(queue.isDurable());
        assertEquals(RabbitMqConfig.DEAD_LETTER_EXCHANGE, queue.getArguments().get("x-dead-letter-exchange"));
        assertEquals(RabbitMqConfig.DEAD_LETTER_ROUTING_KEY, queue.getArguments().get("x-dead-letter-routing-key"));
    }

    @Test
    void deadLetterBinding_shouldBindDlqToDlxWithDeadRoutingKey() {
        Queue dlq = config.deadLetterQueue();
        DirectExchange dlx = config.deadLetterExchange();
        Binding binding = config.deadLetterBinding(dlq, dlx);

        assertEquals(RabbitMqConfig.DEAD_LETTER_QUEUE, dlq.getName());
        assertTrue(dlq.isDurable());
        assertEquals(RabbitMqConfig.DEAD_LETTER_EXCHANGE, binding.getExchange());
        assertEquals(RabbitMqConfig.DEAD_LETTER_ROUTING_KEY, binding.getRoutingKey());
    }
}
