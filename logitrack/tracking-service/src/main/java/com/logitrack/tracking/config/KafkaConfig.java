package com.logitrack.tracking.config;

import com.logitrack.tracking.messaging.KafkaTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfig {

    private static final int PARTITIONS = 3;

    @Bean
    NewTopic orderCreatedTopic() {
        return TopicBuilder.name(KafkaTopics.ORDER_CREATED).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic orderStatusChangedTopic() {
        return TopicBuilder.name(KafkaTopics.ORDER_STATUS_CHANGED).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic deliveryAssignedTopic() {
        return TopicBuilder.name(KafkaTopics.DELIVERY_ASSIGNED).partitions(PARTITIONS).replicas(1).build();
    }

    /**
     * Retries a failing record five times (two seconds apart, enough to ride out a short DynamoDB hiccup)
     * before logging and skipping it.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(2000L, 5L));
    }
}
