package com.logitrack.tracking.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.logitrack.tracking.event.DeliveryAssignedEvent;
import com.logitrack.tracking.event.OrderCreatedEvent;
import com.logitrack.tracking.event.OrderStatusChangedEvent;
import com.logitrack.tracking.service.TrackingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TrackingEventListenerTest {

    @Mock
    private TrackingService trackingService;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private TrackingEventListener listener() {
        return new TrackingEventListener(trackingService, objectMapper);
    }

    @Test
    void orderCreatedIsRecorded() throws Exception {
        UUID orderId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","occurredAt":"2026-01-01T10:00:00Z","orderId":"%s","customerId":"%s",
                 "description":"Box","pickupAddress":"A","deliveryAddress":"B"}"""
                .formatted(UUID.randomUUID(), orderId, UUID.randomUUID());

        listener().onOrderCreated(payload);

        ArgumentCaptor<OrderCreatedEvent> captor = ArgumentCaptor.forClass(OrderCreatedEvent.class);
        verify(trackingService).recordOrderCreated(captor.capture());
        assertThat(captor.getValue().orderId()).isEqualTo(orderId);
    }

    @Test
    void statusChangesAreRecorded() throws Exception {
        UUID orderId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","occurredAt":"2026-01-01T10:00:00Z","orderId":"%s","customerId":"%s",
                 "courierId":"%s","previousStatus":"CRIADO","newStatus":"COLETADO"}"""
                .formatted(UUID.randomUUID(), orderId, UUID.randomUUID(), UUID.randomUUID());

        listener().onOrderStatusChanged(payload);

        ArgumentCaptor<OrderStatusChangedEvent> captor = ArgumentCaptor.forClass(OrderStatusChangedEvent.class);
        verify(trackingService).recordStatusChanged(captor.capture());
        assertThat(captor.getValue().newStatus()).isEqualTo("COLETADO");
    }

    @Test
    void deliveryAssignmentsAreRecorded() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID courierId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","occurredAt":"2026-01-01T10:00:00Z","orderId":"%s","customerId":"%s",
                 "courierId":"%s","deliveryId":"%s","futureField":1}"""
                .formatted(UUID.randomUUID(), orderId, UUID.randomUUID(), courierId, UUID.randomUUID());

        listener().onDeliveryAssigned(payload);

        ArgumentCaptor<DeliveryAssignedEvent> captor = ArgumentCaptor.forClass(DeliveryAssignedEvent.class);
        verify(trackingService).recordDeliveryAssigned(captor.capture());
        assertThat(captor.getValue().courierId()).isEqualTo(courierId);
    }

    @Test
    void invalidPayloadsAreRejectedWithoutRecordingAnything() {
        TrackingEventListener listener = listener();

        assertThatThrownBy(() -> listener.onOrderCreated("garbage")).isInstanceOf(JsonProcessingException.class);
        assertThatThrownBy(() -> listener.onOrderStatusChanged("{")).isInstanceOf(JsonProcessingException.class);
        assertThatThrownBy(() -> listener.onDeliveryAssigned("")).isInstanceOf(JsonProcessingException.class);

        verifyNoInteractions(trackingService);
    }
}
