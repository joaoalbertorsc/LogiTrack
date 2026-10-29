package com.logitrack.delivery.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.logitrack.delivery.entity.Delivery;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class DeliveryEventPublisherTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private Delivery assignedDelivery(UUID orderId, UUID customerId, UUID courierId) {
        Delivery delivery = Delivery.pending(orderId, customerId, "Rua A, 10", "Rua B, 20", NOW);
        ReflectionTestUtils.setField(delivery, "id", UUID.randomUUID());
        delivery.assignTo(courierId, NOW);
        return delivery;
    }

    @Test
    void deliveryAssignedIsPublishedToItsTopicKeyedByOrderId() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID courierId = UUID.randomUUID();
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));
        DeliveryEventPublisher publisher = new DeliveryEventPublisher(kafkaTemplate, objectMapper,
                Clock.fixed(NOW, ZoneOffset.UTC));

        publisher.publishDeliveryAssigned(assignedDelivery(orderId, customerId, courierId));

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("delivery-assigned"), eq(orderId.toString()), payload.capture());
        JsonNode json = objectMapper.readTree(payload.getValue());
        assertThat(json.get("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(json.get("customerId").asText()).isEqualTo(customerId.toString());
        assertThat(json.get("courierId").asText()).isEqualTo(courierId.toString());
        assertThat(json.get("occurredAt").asText()).isEqualTo("2026-01-01T10:00:00Z");
    }

    @Test
    void insideATransactionTheEventIsOnlySentAfterTheCommit() {
        UUID orderId = UUID.randomUUID();
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));
        DeliveryEventPublisher publisher = new DeliveryEventPublisher(kafkaTemplate, objectMapper,
                Clock.fixed(NOW, ZoneOffset.UTC));

        TransactionSynchronizationManager.initSynchronization();
        try {
            publisher.publishDeliveryAssigned(assignedDelivery(orderId, UUID.randomUUID(), UUID.randomUUID()));

            verifyNoInteractions(kafkaTemplate);

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(kafkaTemplate).send(eq("delivery-assigned"), eq(orderId.toString()), anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
