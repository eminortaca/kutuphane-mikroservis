package com.kutuphane.borrowingservice.config;

import com.kutuphane.borrowingservice.event.BorrowingEventPublisher;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Borrowing-Service'in olayları yayınladığı RabbitMQ Topic Exchange ve JSON dönüştürücü ayarları
@Configuration
public class RabbitMqConfig {

    @Bean
    public TopicExchange borrowingExchange() {
        return new TopicExchange(BorrowingEventPublisher.EXCHANGE_NAME, true, false);
    }

    @Bean
    public MessageConverter rabbitMessageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
