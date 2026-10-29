package com.logitrack.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateOrderRequest(
        @NotBlank @Size(max = 500) String description,
        @NotBlank @Size(max = 300) String pickupAddress,
        @NotBlank @Size(max = 300) String deliveryAddress,
        @NotBlank @Size(max = 120) String recipientName) {
}
