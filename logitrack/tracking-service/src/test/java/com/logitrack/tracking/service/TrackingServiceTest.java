package com.logitrack.tracking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TrackingServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private static final Instant CREATED_AT = Instant.parse("2026-01-01T10:00:00.250Z");

    @Mock
    private TrackingEventRepository repository;

    private TrackingService trackingService;

    private final UUID orderId = UUID.randomUUID();
    private final UUID customerId = UUID.randomUUID();
    private final UUID courierId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        trackingService = new TrackingService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private TrackingEvent captureSavedEvent() {
        ArgumentCaptor<TrackingEvent> captor = ArgumentCaptor.forClass(TrackingEvent.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    private static AuthenticatedUser user(UUID id, Role role) {
        return new AuthenticatedUser(id, "Test", "test@logitrack.com", Set.of(role));
    }

    private TrackingEvent stored(String sortKeyTime, TrackingEventType type, String previous, String next,
                                 UUID customer, UUID courier) {
        TrackingEvent event = new TrackingEvent();
        UUID eventId = UUID.randomUUID();
        event.setOrderId(orderId.toString());
        event.setSortKey(sortKeyTime + "#" + eventId);
        event.setEventId(eventId.toString());
        event.setEventType(type.name());
        event.setPreviousStatus(previous);
        event.setNewStatus(next);
        event.setCustomerId(customer == null ? null : customer.toString());
        event.setCourierId(courier == null ? null : courier.toString());
        event.setDescription(type.name());
        event.setOccurredAt(Instant.parse(sortKeyTime));
        return event;
    }

    // ------------------------------------------------------- recording

    @Test
    void orderCreatedStartsTheHistoryInCriado() {
        UUID eventId = UUID.randomUUID();

        trackingService.recordOrderCreated(new OrderCreatedEvent(eventId, CREATED_AT, orderId, customerId, "Box",
                "Rua A, 10", "Rua B, 20"));

        TrackingEvent saved = captureSavedEvent();
        assertThat(saved.getOrderId()).isEqualTo(orderId.toString());
        assertThat(saved.getSortKey()).isEqualTo("2026-01-01T10:00:00.250Z#" + eventId);
        assertThat(saved.getEventId()).isEqualTo(eventId.toString());
        assertThat(saved.getEventType()).isEqualTo("ORDER_CREATED");
        assertThat(saved.getCustomerId()).isEqualTo(customerId.toString());
        assertThat(saved.getPreviousStatus()).isNull();
        assertThat(saved.getNewStatus()).isEqualTo("CRIADO");
        assertThat(saved.getDescription()).contains("Rua A, 10").contains("Rua B, 20");
        assertThat(saved.getOccurredAt()).isEqualTo(CREATED_AT);
        assertThat(saved.getRecordedAt()).isEqualTo(NOW);
    }

    @Test
    void statusChangesKeepThePreviousAndTheNewStatus() {
        trackingService.recordStatusChanged(new OrderStatusChangedEvent(UUID.randomUUID(), CREATED_AT, orderId,
                customerId, courierId, "CRIADO", "COLETADO"));

        TrackingEvent saved = captureSavedEvent();
        assertThat(saved.getEventType()).isEqualTo("ORDER_STATUS_CHANGED");
        assertThat(saved.getPreviousStatus()).isEqualTo("CRIADO");
        assertThat(saved.getNewStatus()).isEqualTo("COLETADO");
        assertThat(saved.getCourierId()).isEqualTo(courierId.toString());
        assertThat(saved.getDescription()).isEqualTo("Status changed from CRIADO to COLETADO");
    }

    @Test
    void courierAssignmentsAreRecordedWithTheCourier() {
        trackingService.recordDeliveryAssigned(new DeliveryAssignedEvent(UUID.randomUUID(), CREATED_AT, orderId,
                customerId, courierId, UUID.randomUUID()));

        TrackingEvent saved = captureSavedEvent();
        assertThat(saved.getEventType()).isEqualTo("DELIVERY_ASSIGNED");
        assertThat(saved.getCourierId()).isEqualTo(courierId.toString());
        assertThat(saved.getNewStatus()).isNull();
    }

    @Test
    void missingEventIdAndTimestampFallBackToGeneratedValues() {
        trackingService.recordStatusChanged(new OrderStatusChangedEvent(null, null, orderId, customerId, null,
                "CRIADO", "CANCELADO"));

        TrackingEvent saved = captureSavedEvent();
        assertThat(saved.getEventId()).isNotBlank();
        assertThat(saved.getOccurredAt()).isEqualTo(NOW);
        assertThat(saved.getSortKey()).startsWith("2026-01-01T12:00:00.000Z#");
        assertThat(saved.getCourierId()).isNull();
    }

    @Test
    void theSameEventAlwaysProducesTheSameKeyWhichMakesRedeliveriesIdempotent() {
        UUID eventId = UUID.randomUUID();
        OrderCreatedEvent event = new OrderCreatedEvent(eventId, CREATED_AT, orderId, customerId, "Box", "A", "B");

        trackingService.recordOrderCreated(event);
        trackingService.recordOrderCreated(event);

        ArgumentCaptor<TrackingEvent> captor = ArgumentCaptor.forClass(TrackingEvent.class);
        verify(repository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().get(0).getSortKey()).isEqualTo(captor.getAllValues().get(1).getSortKey());
        assertThat(captor.getAllValues().get(0).getOrderId()).isEqualTo(captor.getAllValues().get(1).getOrderId());
    }

    // --------------------------------------------------------- history

    private List<TrackingEvent> fullHistory() {
        return List.of(
                stored("2026-01-01T10:00:00.000Z", TrackingEventType.ORDER_CREATED, null, "CRIADO", customerId, null),
                stored("2026-01-01T10:00:01.000Z", TrackingEventType.DELIVERY_ASSIGNED, null, null, customerId,
                        courierId),
                stored("2026-01-01T10:05:00.000Z", TrackingEventType.ORDER_STATUS_CHANGED, "CRIADO", "COLETADO",
                        customerId, courierId));
    }

    @Test
    void theHistoryIsReturnedOldestFirstWithTheCurrentStatus() {
        List<TrackingEvent> events = fullHistory();
        when(repository.findByOrderId(orderId.toString()))
                .thenReturn(List.of(events.get(2), events.get(0), events.get(1)));

        TrackingHistoryResponse history = trackingService.getHistory(orderId, user(UUID.randomUUID(), Role.ADMIN));

        assertThat(history.orderId()).isEqualTo(orderId);
        assertThat(history.currentStatus()).isEqualTo("COLETADO");
        assertThat(history.events()).extracting(event -> event.type().name())
                .containsExactly("ORDER_CREATED", "DELIVERY_ASSIGNED", "ORDER_STATUS_CHANGED");
    }

    @Test
    void theCustomerOfTheOrderCanReadTheHistory() {
        when(repository.findByOrderId(orderId.toString())).thenReturn(fullHistory());

        assertThat(trackingService.getHistory(orderId, user(customerId, Role.CLIENTE)).events()).hasSize(3);
    }

    @Test
    void anotherCustomerCannotReadTheHistory() {
        when(repository.findByOrderId(orderId.toString())).thenReturn(fullHistory());

        assertThatThrownBy(() -> trackingService.getHistory(orderId, user(UUID.randomUUID(), Role.CLIENTE)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void theAssignedCourierCanReadTheHistory() {
        when(repository.findByOrderId(orderId.toString())).thenReturn(fullHistory());

        assertThat(trackingService.getHistory(orderId, user(courierId, Role.ENTREGADOR)).events()).hasSize(3);
    }

    @Test
    void aCourierThatIsNotAssignedCannotReadTheHistory() {
        when(repository.findByOrderId(orderId.toString())).thenReturn(fullHistory());

        assertThatThrownBy(() -> trackingService.getHistory(orderId, user(UUID.randomUUID(), Role.ENTREGADOR)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void ordersWithoutEventsAreReportedAsNotFound() {
        when(repository.findByOrderId(orderId.toString())).thenReturn(List.of());

        assertThatThrownBy(() -> trackingService.getHistory(orderId, user(UUID.randomUUID(), Role.ADMIN)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void readingTheHistoryNeverWritesAnything() {
        when(repository.findByOrderId(orderId.toString())).thenReturn(fullHistory());

        trackingService.getHistory(orderId, user(UUID.randomUUID(), Role.ADMIN));

        verify(repository).findByOrderId(orderId.toString());
        verifyNoMoreInteractions(repository);
    }
}
