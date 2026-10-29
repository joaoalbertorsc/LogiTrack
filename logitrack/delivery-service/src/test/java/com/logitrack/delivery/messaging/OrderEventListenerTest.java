package com.logitrack.delivery.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.logitrack.delivery.event.OrderCreatedEvent;
import com.logitrack.delivery.event.OrderStatusChangedEvent;
import com.logitrack.delivery.service.DeliveryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderEventListenerTest {

    @Mock
    private DeliveryService deliveryService;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void orderCreatedPayloadsAreParsedAndHandedToTheService() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","occurredAt":"2026-01-01T10:00:00Z","orderId":"%s","customerId":"%s",
                 "description":"Box","pickupAddress":"Rua A, 10","deliveryAddress":"Rua B, 20","extra":true}"""
                .formatted(UUID.randomUUID(), orderId, customerId);

        new OrderEventListener(deliveryService, objectMapper).onOrderCreated(payload);

        ArgumentCaptor<OrderCreatedEvent> captor = ArgumentCaptor.forClass(OrderCreatedEvent.class);
        verify(deliveryService).handleOrderCreated(captor.capture());
        OrderCreatedEvent event = captor.getValue();
        assertThat(event.orderId()).isEqualTo(orderId);
        assertThat(event.customerId()).isEqualTo(customerId);
        assertThat(event.pickupAddress()).isEqualTo("Rua A, 10");
        assertThat(event.deliveryAddress()).isEqualTo("Rua B, 20");
    }

    @Test
    void statusChangedPayloadsAreParsedAndHandedToTheService() throws Exception {
        UUID orderId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","occurredAt":"2026-01-01T10:00:00Z","orderId":"%s","customerId":"%s",
                 "courierId":null,"previousStatus":"CRIADO","newStatus":"CANCELADO"}"""
                .formatted(UUID.randomUUID(), orderId, UUID.randomUUID());

        new OrderEventListener(deliveryService, objectMapper).onOrderStatusChanged(payload);

        ArgumentCaptor<OrderStatusChangedEvent> captor = ArgumentCaptor.forClass(OrderStatusChangedEvent.class);
        verify(deliveryService).handleOrderStatusChanged(captor.capture());
        assertThat(captor.getValue().orderId()).isEqualTo(orderId);
        assertThat(captor.getValue().newStatus()).isEqualTo("CANCELADO");
    }

    @Test
    void invalidPayloadsAreRejectedWithoutReachingTheService() {
        OrderEventListener listener = new OrderEventListener(deliveryService, objectMapper);

        assertThatThrownBy(() -> listener.onOrderCreated("{broken")).isInstanceOf(JsonProcessingException.class);
        assertThatThrownBy(() -> listener.onOrderStatusChanged("nope")).isInstanceOf(JsonProcessingException.class);

        verifyNoInteractions(deliveryService);
    }
}
