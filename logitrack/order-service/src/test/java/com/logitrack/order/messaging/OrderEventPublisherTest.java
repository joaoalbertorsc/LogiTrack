package com.logitrack.order.messaging;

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
import com.logitrack.order.entity.Order;
import com.logitrack.order.entity.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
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
class OrderEventPublisherTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private OrderEventPublisher publisher;
    private Order order;
    private UUID orderId;
    private UUID customerId;
    private UUID courierId;

    @BeforeEach
    void setUp() {
        publisher = new OrderEventPublisher(kafkaTemplate, objectMapper, Clock.fixed(NOW, ZoneOffset.UTC));
        orderId = UUID.randomUUID();
        customerId = UUID.randomUUID();
        courierId = UUID.randomUUID();
        order = new Order(customerId, "Box of books", "Rua A, 10", "Rua B, 20", "Maria");
        ReflectionTestUtils.setField(order, "id", orderId);
    }

    private void stubSend() {
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void orderCreatedIsPublishedToItsTopicKeyedByOrderId() throws Exception {
        stubSend();

        publisher.publishOrderCreated(order);

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("order-created"), eq(orderId.toString()), payload.capture());
        JsonNode json = objectMapper.readTree(payload.getValue());
        assertThat(json.get("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(json.get("customerId").asText()).isEqualTo(customerId.toString());
        assertThat(json.get("description").asText()).isEqualTo("Box of books");
        assertThat(json.get("pickupAddress").asText()).isEqualTo("Rua A, 10");
        assertThat(json.get("deliveryAddress").asText()).isEqualTo("Rua B, 20");
        assertThat(json.get("occurredAt").asText()).isEqualTo("2026-01-01T10:00:00Z");
        assertThat(json.get("eventId").asText()).isNotBlank();
    }

    @Test
    void statusChangesCarryThePreviousAndTheNewStatus() throws Exception {
        stubSend();
        order.assignCourier(courierId);
        order.transitionTo(OrderStatus.COLETADO);

        publisher.publishStatusChanged(order, OrderStatus.CRIADO);

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("order-status-changed"), eq(orderId.toString()), payload.capture());
        JsonNode json = objectMapper.readTree(payload.getValue());
        assertThat(json.get("previousStatus").asText()).isEqualTo("CRIADO");
        assertThat(json.get("newStatus").asText()).isEqualTo("COLETADO");
        assertThat(json.get("courierId").asText()).isEqualTo(courierId.toString());
    }

    @Test
    void insideATransactionTheEventIsOnlySentAfterTheCommit() {
        stubSend();
        TransactionSynchronizationManager.initSynchronization();
        try {
            publisher.publishOrderCreated(order);

            verifyNoInteractions(kafkaTemplate);

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(kafkaTemplate).send(eq("order-created"), eq(orderId.toString()), anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void aRolledBackTransactionNeverPublishes() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            publisher.publishOrderCreated(order);

            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

            verifyNoInteractions(kafkaTemplate);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
