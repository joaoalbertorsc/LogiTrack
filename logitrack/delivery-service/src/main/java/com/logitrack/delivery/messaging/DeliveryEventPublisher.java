package com.logitrack.delivery.messaging;

import java.time.Clock;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logitrack.delivery.entity.Delivery;
import com.logitrack.delivery.event.DeliveryAssignedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publishes delivery events as JSON. When called inside a transaction the message is only sent after the
 * commit, so consumers never hear about an assignment that was rolled back.
 */
@Component
public class DeliveryEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(DeliveryEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DeliveryEventPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
                                  Clock clock) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void publishDeliveryAssigned(Delivery delivery) {
        DeliveryAssignedEvent event = new DeliveryAssignedEvent(UUID.randomUUID(), clock.instant(),
                delivery.getOrderId(), delivery.getCustomerId(), delivery.getCourierId(), delivery.getId());
        send(KafkaTopics.DELIVERY_ASSIGNED, delivery.getOrderId(), event);
    }

    private void send(String topic, UUID orderId, Object event) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize " + event.getClass().getSimpleName(), ex);
        }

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
}
