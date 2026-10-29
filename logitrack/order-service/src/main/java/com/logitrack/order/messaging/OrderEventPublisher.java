package com.logitrack.order.messaging;

import java.time.Clock;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logitrack.order.entity.Order;
import com.logitrack.order.entity.OrderStatus;
import com.logitrack.order.event.OrderCreatedEvent;
import com.logitrack.order.event.OrderStatusChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publishes order events as JSON. When called inside a transaction the message is only sent after the
 * commit, so consumers never hear about an order that was rolled back.
 */
@Component
public class OrderEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(OrderEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OrderEventPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper, Clock clock) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void publishOrderCreated(Order order) {
        OrderCreatedEvent event = new OrderCreatedEvent(UUID.randomUUID(), clock.instant(), order.getId(),
                order.getCustomerId(), order.getDescription(), order.getPickupAddress(), order.getDeliveryAddress());
        send(KafkaTopics.ORDER_CREATED, order.getId(), event);
    }

    public void publishStatusChanged(Order order, OrderStatus previousStatus) {
        OrderStatusChangedEvent event = new OrderStatusChangedEvent(UUID.randomUUID(), clock.instant(),
                order.getId(), order.getCustomerId(), order.getCourierId(), previousStatus, order.getStatus());
        send(KafkaTopics.ORDER_STATUS_CHANGED, order.getId(), event);
    }

    private void send(String topic, UUID orderId, Object event) {
        String payload = serialize(event);
        Runnable send = () -> kafkaTemplate.send(topic, orderId.toString(), payload)
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.error("Failed to publish event to {} for order {}", topic, orderId, error);
                    } else {
                        log.info("Published event to {} for order {}", topic, orderId);
                    }
                });

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    private String serialize(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize " + event.getClass().getSimpleName(), ex);
        }
    }
}
