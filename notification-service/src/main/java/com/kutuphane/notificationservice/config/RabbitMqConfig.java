package com.kutuphane.notificationservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// RabbitMQ Exchange, Queue, Binding, Dead Letter Queue (DLQ) ve JSON dönüştürücü tanımları.
// Ana kuyrukta 3 denemede de işlenemeyen hatalı mesajlar otomatik olarak DLQ kuyruğuna aktarılır.
@Configuration
public class RabbitMqConfig {

    public static final String BORROWING_EXCHANGE = "kutuphane.borrowing.exchange";
    public static final String NOTIFICATION_QUEUE = "kutuphane.notification.queue";
    public static final String BORROWING_ROUTING_PATTERN = "borrowing.#";

    public static final String DEAD_LETTER_EXCHANGE = "kutuphane.notification.dlx";
    public static final String DEAD_LETTER_QUEUE = "kutuphane.notification.dlq";
    public static final String DEAD_LETTER_ROUTING_KEY = "notification.dead";

    @Bean
    public TopicExchange borrowingExchange() {
        return new TopicExchange(BORROWING_EXCHANGE, true, false);
    }

    @Bean
    public Queue notificationQueue() {
        return QueueBuilder.durable(NOTIFICATION_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding notificationBinding(Queue notificationQueue, TopicExchange borrowingExchange) {
        return BindingBuilder.bind(notificationQueue)
                .to(borrowingExchange)
                .with(BORROWING_ROUTING_PATTERN);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding deadLetterBinding(Queue deadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(deadLetterQueue)
                .to(deadLetterExchange)
                .with(DEAD_LETTER_ROUTING_KEY);
    }

    @Bean
    public MessageConverter rabbitMessageConverter() {
        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter();
        // Mesaj farklı mikroservisten (farklı paket adıyla) geldiği için
        // @RabbitListener metodundaki parametre tipine doğrudan dönüştürmesini sağlar.
        converter.setAlwaysConvertToInferredType(true);
        return converter;
    }
}
