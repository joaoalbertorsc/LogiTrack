package com.logitrack.tracking.event;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Consumed from {@code order-status-changed}; published by the order-service.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderStatusChangedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID customerId,
        UUID courierId,
        String previousStatus,
        String newStatus) {
}
