package com.logitrack.order.event;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Consumed from {@code delivery-assigned}; published by the delivery-service. Unknown fields are ignored so
 * the producer can evolve the event without breaking this consumer.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeliveryAssignedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID customerId,
        UUID courierId,
        UUID deliveryId) {
}
