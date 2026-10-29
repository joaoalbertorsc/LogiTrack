package com.logitrack.delivery.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Published to {@code delivery-assigned} when a courier takes over an order.
 */
public record DeliveryAssignedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID customerId,
        UUID courierId,
        UUID deliveryId) {
}
