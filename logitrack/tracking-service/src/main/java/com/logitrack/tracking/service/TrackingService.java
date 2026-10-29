package com.logitrack.tracking.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.logitrack.tracking.dto.TrackingEventResponse;
import com.logitrack.tracking.dto.TrackingHistoryResponse;
import com.logitrack.tracking.entity.TrackingEvent;
import com.logitrack.tracking.entity.TrackingEventType;
import com.logitrack.tracking.event.DeliveryAssignedEvent;
import com.logitrack.tracking.event.OrderCreatedEvent;
import com.logitrack.tracking.event.OrderStatusChangedEvent;
import com.logitrack.tracking.exception.ForbiddenOperationException;
import com.logitrack.tracking.exception.ResourceNotFoundException;
import com.logitrack.tracking.repository.TrackingEventRepository;
import com.logitrack.tracking.security.AuthenticatedUser;
import com.logitrack.tracking.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Turns the events published by the other services into an append-only history per order and serves it back.
 */
@Service
public class TrackingService {

    static final String INITIAL_STATUS = "CRIADO";

    /** Fixed width, so sort keys compare chronologically as plain strings. */
    private static final DateTimeFormatter SORT_KEY_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private static final Logger log = LoggerFactory.getLogger(TrackingService.class);

    private final TrackingEventRepository repository;
    private final Clock clock;

    public TrackingService(TrackingEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public void recordOrderCreated(OrderCreatedEvent event) {
        save(newEvent(event.eventId(), event.occurredAt(), event.orderId(), TrackingEventType.ORDER_CREATED)
                .customer(event.customerId())
                .statuses(null, INITIAL_STATUS)
                .description("Order created: " + event.pickupAddress() + " -> " + event.deliveryAddress())
                .build());
    }

    public void recordStatusChanged(OrderStatusChangedEvent event) {
        save(newEvent(event.eventId(), event.occurredAt(), event.orderId(), TrackingEventType.ORDER_STATUS_CHANGED)
                .customer(event.customerId())
                .courier(event.courierId())
                .statuses(event.previousStatus(), event.newStatus())
                .description("Status changed from " + event.previousStatus() + " to " + event.newStatus())
                .build());
    }

    public void recordDeliveryAssigned(DeliveryAssignedEvent event) {
        save(newEvent(event.eventId(), event.occurredAt(), event.orderId(), TrackingEventType.DELIVERY_ASSIGNED)
                .customer(event.customerId())
                .courier(event.courierId())
                .description("Courier assigned to the order")
                .build());
    }

    /**
     * Returns the history of an order. ADMIN may read any order, CLIENTE only the orders they placed and
     * ENTREGADOR only the orders assigned to them.
     */
    public TrackingHistoryResponse getHistory(UUID orderId, AuthenticatedUser caller) {
        List<TrackingEvent> events = repository.findByOrderId(orderId.toString()).stream()
                .sorted(Comparator.comparing(TrackingEvent::getSortKey))
                .toList();
        if (events.isEmpty()) {
            throw new ResourceNotFoundException("No tracking history for order " + orderId);
        }
        if (!canView(caller, events)) {
            throw new ForbiddenOperationException("You do not have access to this order's history");
        }

        String currentStatus = events.stream()
                .map(TrackingEvent::getNewStatus)
                .filter(status -> status != null)
                .reduce((first, second) -> second)
                .orElse(null);
        return new TrackingHistoryResponse(orderId, currentStatus,
                events.stream().map(TrackingEventResponse::from).toList());
    }

    private boolean canView(AuthenticatedUser caller, List<TrackingEvent> events) {
        if (caller.isAdmin()) {
            return true;
        }
        String callerId = caller.id().toString();
        if (caller.hasRole(Role.CLIENTE)) {
            return events.stream().anyMatch(event -> callerId.equals(event.getCustomerId()));
        }
        if (caller.hasRole(Role.ENTREGADOR)) {
            return events.stream().anyMatch(event -> callerId.equals(event.getCourierId()));
        }
        return false;
    }

    private void save(TrackingEvent event) {
        repository.save(event);
        log.info("Recorded {} for order {}", event.getEventType(), event.getOrderId());
    }

    private EventBuilder newEvent(UUID eventId, Instant occurredAt, UUID orderId, TrackingEventType type) {
        return new EventBuilder(eventId != null ? eventId : UUID.randomUUID(),
                occurredAt != null ? occurredAt : clock.instant(), orderId, type, clock.instant());
    }

    private static final class EventBuilder {

        private final TrackingEvent event = new TrackingEvent();

        EventBuilder(UUID eventId, Instant occurredAt, UUID orderId, TrackingEventType type, Instant recordedAt) {
            event.setOrderId(orderId.toString());
            event.setSortKey(SORT_KEY_TIME.format(occurredAt) + "#" + eventId);
            event.setEventId(eventId.toString());
            event.setEventType(type.name());
            event.setOccurredAt(occurredAt);
            event.setRecordedAt(recordedAt);
        }

        EventBuilder customer(UUID customerId) {
            event.setCustomerId(customerId == null ? null : customerId.toString());
            return this;
        }

        EventBuilder courier(UUID courierId) {
            event.setCourierId(courierId == null ? null : courierId.toString());
            return this;
        }

        EventBuilder statuses(String previous, String next) {
            event.setPreviousStatus(previous);
            event.setNewStatus(next);
            return this;
        }

        EventBuilder description(String description) {
            event.setDescription(description);
            return this;
        }

        TrackingEvent build() {
            return event;
        }
    }
}
