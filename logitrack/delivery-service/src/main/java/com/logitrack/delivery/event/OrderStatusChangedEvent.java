package com.logitrack.delivery.event;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Consumed from {@code order-status-changed}; published by the order-service. Statuses stay plain strings so
 * a status added later by the order-service never breaks this consumer.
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
