package com.logitrack.delivery.dto;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.delivery.entity.Delivery;
import com.logitrack.delivery.entity.DeliveryStatus;

public record DeliveryResponse(
        UUID id,
        UUID orderId,
        UUID customerId,
        UUID courierId,
        String pickupAddress,
        String deliveryAddress,
        DeliveryStatus status,
        Instant createdAt,
        Instant assignedAt,
        Instant closedAt) {

    public static DeliveryResponse from(Delivery delivery) {
        return new DeliveryResponse(delivery.getId(), delivery.getOrderId(), delivery.getCustomerId(),
                delivery.getCourierId(), delivery.getPickupAddress(), delivery.getDeliveryAddress(),
                delivery.getStatus(), delivery.getCreatedAt(), delivery.getAssignedAt(), delivery.getClosedAt());
    }
}
