package com.logitrack.order.event;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.order.entity.OrderStatus;

/**
 * Published to {@code order-status-changed} on every status transition, including cancellation.
 */
public record OrderStatusChangedEvent(
        UUID eventId,
        Instant occurredAt,
        UUID orderId,
        UUID customerId,
        UUID courierId,
        OrderStatus previousStatus,
        OrderStatus newStatus) {
}
