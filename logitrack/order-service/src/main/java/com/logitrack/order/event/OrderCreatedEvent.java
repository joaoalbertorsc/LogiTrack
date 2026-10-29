package com.logitrack.order.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Published to {@code order-created} when an order is placed.
 */
public record OrderCreatedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID customerId,
        String description,
        String pickupAddress,
        String deliveryAddress) {
}
