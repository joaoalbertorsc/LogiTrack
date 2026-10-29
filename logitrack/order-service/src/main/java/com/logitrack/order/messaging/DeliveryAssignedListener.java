package com.logitrack.order.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logitrack.order.event.DeliveryAssignedEvent;
import com.logitrack.order.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Records which courier the delivery-service assigned to each order.
 */
@Component
public class DeliveryAssignedListener {

    private static final Logger log = LoggerFactory.getLogger(DeliveryAssignedListener.class);

    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    public DeliveryAssignedListener(OrderService orderService, ObjectMapper objectMapper) {
        this.orderService = orderService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = KafkaTopics.DELIVERY_ASSIGNED)
    public void onDeliveryAssigned(String payload) throws JsonProcessingException {
        DeliveryAssignedEvent event = objectMapper.readValue(payload, DeliveryAssignedEvent.class);
        log.info("Received delivery-assigned for order {} (courier {})", event.orderId(), event.courierId());
        orderService.assignCourier(event.orderId(), event.courierId());
    }
}
