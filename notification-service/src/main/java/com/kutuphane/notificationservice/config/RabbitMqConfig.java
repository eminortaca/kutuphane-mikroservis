package com.kutuphane.notificationservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// RabbitMQ Exchange, Queue, Binding ve JSON dönüştürücü tanımları.
// "borrowing.#" kalıbı sayesinde borrowing.borrowed, borrowing.returned ve borrowing.overdue
// olaylarının tamamı kutuphane.notification.queue kuyruğuna yönlenir.
@Configuration
public class RabbitMqConfig {

    public static final String BORROWING_EXCHANGE = "kutuphane.borrowing.exchange";
    public static final String NOTIFICATION_QUEUE = "kutuphane.notification.queue";
    public static final String BORROWING_ROUTING_PATTERN = "borrowing.#";

    @Bean
    public TopicExchange borrowingExchange() {
        return new TopicExchange(BORROWING_EXCHANGE, true, false);
    }

    @Bean
    public Queue notificationQueue() {
        return new Queue(NOTIFICATION_QUEUE, true);
    }

    @Bean
    public Binding notificationBinding(Queue notificationQueue, TopicExchange borrowingExchange) {
        return BindingBuilder.bind(notificationQueue)
                .to(borrowingExchange)
                .with(BORROWING_ROUTING_PATTERN);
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
