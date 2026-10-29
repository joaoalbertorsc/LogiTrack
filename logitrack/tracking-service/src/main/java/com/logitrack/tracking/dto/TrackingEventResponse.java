package com.logitrack.tracking.dto;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.tracking.entity.TrackingEvent;
import com.logitrack.tracking.entity.TrackingEventType;

public record TrackingEventResponse(
        UUID eventId,
        TrackingEventType type,
        String description,
        String previousStatus,
        String newStatus,
        UUID courierId,
        Instant occurredAt) {

    public static TrackingEventResponse from(TrackingEvent event) {
        return new TrackingEventResponse(
                UUID.fromString(event.getEventId()),
                TrackingEventType.valueOf(event.getEventType()),
                event.getDescription(),
                event.getPreviousStatus(),
                event.getNewStatus(),
                event.getCourierId() == null ? null : UUID.fromString(event.getCourierId()),
                event.getOccurredAt());
    }
}
