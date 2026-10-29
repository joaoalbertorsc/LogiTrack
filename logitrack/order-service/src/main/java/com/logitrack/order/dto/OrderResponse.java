package com.logitrack.order.dto;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.order.entity.Order;
import com.logitrack.order.entity.OrderStatus;

public record OrderResponse(
        UUID id,
        UUID customerId,
        UUID courierId,
        String description,
        String pickupAddress,
        String deliveryAddress,
        String recipientName,
        OrderStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getId(), order.getCustomerId(), order.getCourierId(), order.getDescription(),
                order.getPickupAddress(), order.getDeliveryAddress(), order.getRecipientName(), order.getStatus(),
                order.getCreatedAt(), order.getUpdatedAt());
    }
}
