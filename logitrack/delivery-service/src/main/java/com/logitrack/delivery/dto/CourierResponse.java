package com.logitrack.delivery.dto;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.delivery.entity.Courier;
import com.logitrack.delivery.entity.CourierStatus;

public record CourierResponse(UUID id, String name, CourierStatus status, int activeDeliveries,
                              Instant lastAssignedAt) {

    public static CourierResponse from(Courier courier) {
        return new CourierResponse(courier.getId(), courier.getName(), courier.getStatus(),
                courier.getActiveDeliveries(), courier.getLastAssignedAt());
    }
}
