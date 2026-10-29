package com.logitrack.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.logitrack.delivery.config.DeliveryProperties;
import com.logitrack.delivery.dto.DeliveryResponse;
import com.logitrack.delivery.entity.Courier;
import com.logitrack.delivery.entity.Delivery;
import com.logitrack.delivery.entity.DeliveryStatus;
import com.logitrack.delivery.event.OrderCreatedEvent;
import com.logitrack.delivery.event.OrderStatusChangedEvent;
import com.logitrack.delivery.exception.ForbiddenOperationException;
import com.logitrack.delivery.exception.ResourceNotFoundException;
import com.logitrack.delivery.messaging.DeliveryEventPublisher;
import com.logitrack.delivery.repository.CourierRepository;
import com.logitrack.delivery.repository.DeliveryRepository;
import com.logitrack.delivery.security.AuthenticatedUser;
import com.logitrack.delivery.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final int MAX_ACTIVE = 3;
    private static final Pageable PAGE = PageRequest.of(0, 20);

    @Mock
    private DeliveryRepository deliveryRepository;

    @Mock
    private CourierRepository courierRepository;

    @Mock
    private DeliveryEventPublisher eventPublisher;

    private DeliveryService deliveryService;

    @BeforeEach
    void setUp() {
        deliveryService = new DeliveryService(deliveryRepository, courierRepository, eventPublisher,
                new DeliveryProperties(MAX_ACTIVE), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Courier onlineCourier() {
        Courier courier = new Courier(UUID.randomUUID(), "Rui", NOW.minusSeconds(3600));
        courier.goOnline();
        return courier;
    }

    private static OrderCreatedEvent orderCreated(UUID orderId) {
        return new OrderCreatedEvent(UUID.randomUUID(), NOW, orderId, UUID.randomUUID(), "Box",
                "Rua A, 10", "Rua B, 20");
    }

    private static OrderStatusChangedEvent statusChanged(UUID orderId, String previous, String next) {
        return new OrderStatusChangedEvent(UUID.randomUUID(), NOW, orderId, UUID.randomUUID(), null, previous, next);
    }

    private static Delivery assignedDelivery(UUID orderId, UUID courierId) {
        Delivery delivery = Delivery.pending(orderId, UUID.randomUUID(), "Rua A, 10", "Rua B, 20", NOW);
        ReflectionTestUtils.setField(delivery, "id", UUID.randomUUID());
        delivery.assignTo(courierId, NOW);
        return delivery;
    }

    private static AuthenticatedUser user(UUID id, Role role) {
        return new AuthenticatedUser(id, "Test", "test@logitrack.com", Set.of(role));
    }

    private void stubSaveReturnsArgument() {
        when(deliveryRepository.save(any(Delivery.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    // ----------------------------------------------------- order-created

    @Test
    void orderCreatedAssignsTheLeastLoadedAvailableCourierAndPublishesTheAssignment() {
        UUID orderId = UUID.randomUUID();
        Courier courier = onlineCourier();
        when(deliveryRepository.existsByOrderId(orderId)).thenReturn(false);
        stubSaveReturnsArgument();
        when(courierRepository.findNextAssignable(MAX_ACTIVE)).thenReturn(Optional.of(courier));

        deliveryService.handleOrderCreated(orderCreated(orderId));

        ArgumentCaptor<Delivery> captor = ArgumentCaptor.forClass(Delivery.class);
        verify(eventPublisher).publishDeliveryAssigned(captor.capture());
        Delivery delivery = captor.getValue();
        assertThat(delivery.getOrderId()).isEqualTo(orderId);
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        assertThat(delivery.getCourierId()).isEqualTo(courier.getId());
        assertThat(delivery.getAssignedAt()).isEqualTo(NOW);
        assertThat(courier.getActiveDeliveries()).isEqualTo(1);
        assertThat(courier.getLastAssignedAt()).isEqualTo(NOW);
        verify(courierRepository).save(courier);
    }

    @Test
    void orderCreatedKeepsTheDeliveryPendingWhenNoCourierHasCapacity() {
        UUID orderId = UUID.randomUUID();
        when(deliveryRepository.existsByOrderId(orderId)).thenReturn(false);
        stubSaveReturnsArgument();
        when(courierRepository.findNextAssignable(MAX_ACTIVE)).thenReturn(Optional.empty());

        deliveryService.handleOrderCreated(orderCreated(orderId));

        ArgumentCaptor<Delivery> captor = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(DeliveryStatus.PENDING_ASSIGNMENT);
        assertThat(captor.getValue().getCourierId()).isNull();
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void duplicatedOrderCreatedEventsAreIgnored() {
        UUID orderId = UUID.randomUUID();
        when(deliveryRepository.existsByOrderId(orderId)).thenReturn(true);

        deliveryService.handleOrderCreated(orderCreated(orderId));

        verify(deliveryRepository, never()).save(any());
        verifyNoInteractions(courierRepository, eventPublisher);
    }

    // ------------------------------------------------ order-status-changed

    @Test
    void aDeliveredOrderCompletesTheDeliveryAndFreesTheCourier() {
        UUID orderId = UUID.randomUUID();
        Courier courier = onlineCourier();
        courier.registerAssignment(NOW.minusSeconds(60));
        Delivery delivery = assignedDelivery(orderId, courier.getId());
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.of(delivery));
        when(courierRepository.findByIdForUpdate(courier.getId())).thenReturn(Optional.of(courier));
        when(deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT))
                .thenReturn(List.of());

        deliveryService.handleOrderStatusChanged(statusChanged(orderId, "EM_ROTA", "ENTREGUE"));

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.COMPLETED);
        assertThat(delivery.getClosedAt()).isEqualTo(NOW);
        assertThat(courier.getActiveDeliveries()).isZero();
        verify(courierRepository).save(courier);
    }

    @Test
    void aCancelledOrderCancelsTheDeliveryAndFreesTheCourier() {
        UUID orderId = UUID.randomUUID();
        Courier courier = onlineCourier();
        courier.registerAssignment(NOW.minusSeconds(60));
        Delivery delivery = assignedDelivery(orderId, courier.getId());
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.of(delivery));
        when(courierRepository.findByIdForUpdate(courier.getId())).thenReturn(Optional.of(courier));
        when(deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT))
                .thenReturn(List.of());

        deliveryService.handleOrderStatusChanged(statusChanged(orderId, "CRIADO", "CANCELADO"));

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        assertThat(courier.getActiveDeliveries()).isZero();
    }

    @Test
    void cancellingAPendingDeliveryDoesNotTouchAnyCourier() {
        UUID orderId = UUID.randomUUID();
        Delivery delivery = Delivery.pending(orderId, UUID.randomUUID(), "Rua A, 10", "Rua B, 20", NOW);
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.of(delivery));
        when(deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT))
                .thenReturn(List.of());

        deliveryService.handleOrderStatusChanged(statusChanged(orderId, "CRIADO", "CANCELADO"));

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        verify(courierRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void aCancellationThatOvertakesOrderCreatedIsRememberedSoTheLateEventIsIgnored() {
        UUID orderId = UUID.randomUUID();
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.empty());

        deliveryService.handleOrderStatusChanged(statusChanged(orderId, "CRIADO", "CANCELADO"));

        ArgumentCaptor<Delivery> captor = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepository).save(captor.capture());
        assertThat(captor.getValue().getOrderId()).isEqualTo(orderId);
        assertThat(captor.getValue().getStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        verifyNoInteractions(courierRepository, eventPublisher);
    }

    @Test
    void freeingACourierAssignsTheOldestWaitingDelivery() {
        UUID orderId = UUID.randomUUID();
        Courier courier = onlineCourier();
        courier.registerAssignment(NOW.minusSeconds(60));
        Delivery finished = assignedDelivery(orderId, courier.getId());
        Delivery waiting = Delivery.pending(UUID.randomUUID(), UUID.randomUUID(), "Rua C, 30", "Rua D, 40", NOW);
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.of(finished));
        when(courierRepository.findByIdForUpdate(courier.getId())).thenReturn(Optional.of(courier));
        when(deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT))
                .thenReturn(List.of(waiting));
        when(courierRepository.findNextAssignable(MAX_ACTIVE)).thenReturn(Optional.of(courier));

        deliveryService.handleOrderStatusChanged(statusChanged(orderId, "EM_ROTA", "ENTREGUE"));

        assertThat(waiting.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        assertThat(waiting.getCourierId()).isEqualTo(courier.getId());
        assertThat(courier.getActiveDeliveries()).isEqualTo(1);
        verify(eventPublisher).publishDeliveryAssigned(waiting);
    }

    @Test
    void intermediateStatusChangesAreIgnored() {
        deliveryService.handleOrderStatusChanged(statusChanged(UUID.randomUUID(), "CRIADO", "COLETADO"));
        deliveryService.handleOrderStatusChanged(statusChanged(UUID.randomUUID(), "COLETADO", "EM_ROTA"));

        verifyNoInteractions(deliveryRepository, courierRepository, eventPublisher);
    }

    @Test
    void closingAnAlreadyClosedDeliveryIsANoOp() {
        UUID orderId = UUID.randomUUID();
        Delivery delivery = Delivery.cancelledBeforeCreation(orderId, UUID.randomUUID(), NOW);
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.of(delivery));
        when(deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT))
                .thenReturn(List.of());

        deliveryService.handleOrderStatusChanged(statusChanged(orderId, "CRIADO", "CANCELADO"));

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.CANCELLED);
        verify(deliveryRepository, never()).save(any());
        verifyNoInteractions(courierRepository);
    }

    @Test
    void aDeliveredEventWithoutADeliveryRecordIsIgnored() {
        UUID orderId = UUID.randomUUID();
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.empty());

        deliveryService.handleOrderStatusChanged(statusChanged(orderId, "EM_ROTA", "ENTREGUE"));

        verify(deliveryRepository, never()).save(any());
    }

    // ----------------------------------------------------- assignPending

    @Test
    void assignPendingStopsAtTheFirstDeliveryThatCannotBeAssigned() {
        Delivery first = Delivery.pending(UUID.randomUUID(), UUID.randomUUID(), "A", "B", NOW);
        Delivery second = Delivery.pending(UUID.randomUUID(), UUID.randomUUID(), "C", "D", NOW);
        Courier courier = onlineCourier();
        when(deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT))
                .thenReturn(List.of(first, second));
        when(courierRepository.findNextAssignable(MAX_ACTIVE))
                .thenReturn(Optional.of(courier))
                .thenReturn(Optional.empty());

        int assigned = deliveryService.assignPending();

        assertThat(assigned).isEqualTo(1);
        assertThat(first.getStatus()).isEqualTo(DeliveryStatus.ASSIGNED);
        assertThat(second.getStatus()).isEqualTo(DeliveryStatus.PENDING_ASSIGNMENT);
    }

    // ---------------------------------------------------------- queries

    @Test
    void anAdminListsEveryDelivery() {
        Delivery delivery = Delivery.pending(UUID.randomUUID(), UUID.randomUUID(), "A", "B", NOW);
        when(deliveryRepository.findAll(PAGE)).thenReturn(new PageImpl<>(List.of(delivery)));

        Page<DeliveryResponse> page = deliveryService.list(user(UUID.randomUUID(), Role.ADMIN), null, PAGE);

        assertThat(page.getContent()).hasSize(1);
    }

    @Test
    void anAdminCanFilterByStatus() {
        when(deliveryRepository.findByStatus(DeliveryStatus.PENDING_ASSIGNMENT, PAGE)).thenReturn(Page.empty());

        deliveryService.list(user(UUID.randomUUID(), Role.ADMIN), DeliveryStatus.PENDING_ASSIGNMENT, PAGE);

        verify(deliveryRepository).findByStatus(DeliveryStatus.PENDING_ASSIGNMENT, PAGE);
    }

    @Test
    void aCourierOnlyListsItsOwnDeliveries() {
        UUID courierId = UUID.randomUUID();
        when(deliveryRepository.findByCourierId(courierId, PAGE)).thenReturn(Page.empty());

        deliveryService.list(user(courierId, Role.ENTREGADOR), null, PAGE);

        verify(deliveryRepository).findByCourierId(courierId, PAGE);
        verify(deliveryRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void aClienteCannotListDeliveries() {
        assertThatThrownBy(() -> deliveryService.list(user(UUID.randomUUID(), Role.CLIENTE), null, PAGE))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void theAssignedCourierCanReadTheDeliveryOfAnOrder() {
        UUID orderId = UUID.randomUUID();
        UUID courierId = UUID.randomUUID();
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.of(assignedDelivery(orderId, courierId)));

        DeliveryResponse response = deliveryService.findByOrderId(orderId, user(courierId, Role.ENTREGADOR));

        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.status()).isEqualTo(DeliveryStatus.ASSIGNED);
    }

    @Test
    void anotherCourierCannotReadTheDelivery() {
        UUID orderId = UUID.randomUUID();
        when(deliveryRepository.findByOrderId(orderId))
                .thenReturn(Optional.of(assignedDelivery(orderId, UUID.randomUUID())));

        assertThatThrownBy(() -> deliveryService.findByOrderId(orderId, user(UUID.randomUUID(), Role.ENTREGADOR)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void anAdminCanReadAnyDelivery() {
        UUID orderId = UUID.randomUUID();
        when(deliveryRepository.findByOrderId(orderId))
                .thenReturn(Optional.of(assignedDelivery(orderId, UUID.randomUUID())));

        assertThat(deliveryService.findByOrderId(orderId, user(UUID.randomUUID(), Role.ADMIN)).orderId())
                .isEqualTo(orderId);
    }

    @Test
    void readingAnUnknownDeliveryFails() {
        UUID orderId = UUID.randomUUID();
        when(deliveryRepository.findByOrderId(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deliveryService.findByOrderId(orderId, user(UUID.randomUUID(), Role.ADMIN)))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
