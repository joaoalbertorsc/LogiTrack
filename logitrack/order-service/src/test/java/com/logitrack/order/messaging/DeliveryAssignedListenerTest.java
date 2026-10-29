package com.logitrack.order.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.logitrack.order.service.OrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeliveryAssignedListenerTest {

    @Mock
    private OrderService orderService;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void forwardsTheAssignmentToTheOrderService() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID courierId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","occurredAt":"2026-01-01T10:00:00Z","orderId":"%s","customerId":"%s",
                 "courierId":"%s","deliveryId":"%s","someFutureField":42}"""
                .formatted(UUID.randomUUID(), orderId, UUID.randomUUID(), courierId, UUID.randomUUID());

        new DeliveryAssignedListener(orderService, objectMapper).onDeliveryAssigned(payload);

        verify(orderService).assignCourier(orderId, courierId);
    }

    @Test
    void rejectsPayloadsThatAreNotJson() {
        DeliveryAssignedListener listener = new DeliveryAssignedListener(orderService, objectMapper);

        assertThatThrownBy(() -> listener.onDeliveryAssigned("not-json")).isInstanceOf(JsonProcessingException.class);

        verifyNoInteractions(orderService);
    }
}
