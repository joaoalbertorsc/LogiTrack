package com.logitrack.tracking.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logitrack.tracking.event.DeliveryAssignedEvent;
import com.logitrack.tracking.event.OrderCreatedEvent;
import com.logitrack.tracking.event.OrderStatusChangedEvent;
import com.logitrack.tracking.service.TrackingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes every event that matters to an order's history.
 */
@Component
public class TrackingEventListener {

    private static final Logger log = LoggerFactory.getLogger(TrackingEventListener.class);

    private final TrackingService trackingService;
    private final ObjectMapper objectMapper;

    public TrackingEventListener(TrackingService trackingService, ObjectMapper objectMapper) {
        this.trackingService = trackingService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = KafkaTopics.ORDER_CREATED)
    public void onOrderCreated(String payload) throws JsonProcessingException {
        OrderCreatedEvent event = objectMapper.readValue(payload, OrderCreatedEvent.class);
        log.info("Received order-created for order {}", event.orderId());
        trackingService.recordOrderCreated(event);
    }

    @KafkaListener(topics = KafkaTopics.ORDER_STATUS_CHANGED)
    public void onOrderStatusChanged(String payload) throws JsonProcessingException {
        OrderStatusChangedEvent event = objectMapper.readValue(payload, OrderStatusChangedEvent.class);
        log.info("Received order-status-changed for order {}", event.orderId());
        trackingService.recordStatusChanged(event);
    }

    @KafkaListener(topics = KafkaTopics.DELIVERY_ASSIGNED)
    public void onDeliveryAssigned(String payload) throws JsonProcessingException {
        DeliveryAssignedEvent event = objectMapper.readValue(payload, DeliveryAssignedEvent.class);
        log.info("Received delivery-assigned for order {}", event.orderId());
        trackingService.recordDeliveryAssigned(event);
    }
}
