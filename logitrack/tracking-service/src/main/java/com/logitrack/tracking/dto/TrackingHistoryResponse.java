package com.logitrack.tracking.dto;

import java.util.List;
import java.util.UUID;

/**
 * The full history of an order, oldest event first.
 */
public record TrackingHistoryResponse(UUID orderId, String currentStatus, List<TrackingEventResponse> events) {
}
