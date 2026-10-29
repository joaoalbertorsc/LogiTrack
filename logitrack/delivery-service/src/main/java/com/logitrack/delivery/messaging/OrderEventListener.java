package com.logitrack.delivery.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logitrack.delivery.event.OrderCreatedEvent;
import com.logitrack.delivery.event.OrderStatusChangedEvent;
import com.logitrack.delivery.service.DeliveryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Entry point of the order events consumed by the delivery-service.
 */
@Component
public class OrderEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    private final DeliveryService deliveryService;
    private final ObjectMapper objectMapper;

    public OrderEventListener(DeliveryService deliveryService, ObjectMapper objectMapper) {
        this.deliveryService = deliveryService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = KafkaTopics.ORDER_CREATED)
    public void onOrderCreated(String payload) throws JsonProcessingException {
        OrderCreatedEvent event = objectMapper.readValue(payload, OrderCreatedEvent.class);
        log.info("Received order-created for order {}", event.orderId());
        deliveryService.handleOrderCreated(event);
    }

    @KafkaListener(topics = KafkaTopics.ORDER_STATUS_CHANGED)
    public void onOrderStatusChanged(String payload) throws JsonProcessingException {
        OrderStatusChangedEvent event = objectMapper.readValue(payload, OrderStatusChangedEvent.class);
        log.info("Received order-status-changed for order {}: {} -> {}", event.orderId(), event.previousStatus(),
                event.newStatus());
        deliveryService.handleOrderStatusChanged(event);
    }
}
