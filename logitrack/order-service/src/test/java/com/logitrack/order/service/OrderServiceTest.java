package com.logitrack.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.logitrack.order.dto.CreateOrderRequest;
import com.logitrack.order.dto.OrderResponse;
import com.logitrack.order.entity.Order;
import com.logitrack.order.entity.OrderStatus;
import com.logitrack.order.exception.ForbiddenOperationException;
import com.logitrack.order.exception.InvalidStatusTransitionException;
import com.logitrack.order.exception.ResourceNotFoundException;
import com.logitrack.order.messaging.OrderEventPublisher;
import com.logitrack.order.repository.OrderRepository;
import com.logitrack.order.security.AuthenticatedUser;
import com.logitrack.order.security.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final UUID CUSTOMER_ID = UUID.randomUUID();
    private static final UUID COURIER_ID = UUID.randomUUID();
    private static final Pageable PAGE = PageRequest.of(0, 20);

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderEventPublisher eventPublisher;

    @InjectMocks
    private OrderService orderService;

    private static AuthenticatedUser user(UUID id, Role role) {
        return new AuthenticatedUser(id, "Test", "test@logitrack.com", Set.of(role));
    }

    private static Order order(OrderStatus status, UUID courierId) {
        Order order = new Order(CUSTOMER_ID, "Box of books", "Rua A, 10", "Rua B, 20", "Maria");
        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(order, "status", status);
        order.assignCourier(courierId);
        return order;
    }

    private void stubSaveReturnsArgument() {
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    // ---------------------------------------------------------------- create

    @Test
    void createStoresAnOrderInCriadoOwnedByTheCallerAndPublishesTheEvent() {
        stubSaveReturnsArgument();
        CreateOrderRequest request = new CreateOrderRequest(" Box of books ", "Rua A, 10", "Rua B, 20", "Maria");

        OrderResponse response = orderService.create(request, user(CUSTOMER_ID, Role.CLIENTE));

        assertThat(response.status()).isEqualTo(OrderStatus.CRIADO);
        assertThat(response.customerId()).isEqualTo(CUSTOMER_ID);
        assertThat(response.description()).isEqualTo("Box of books");
        assertThat(response.courierId()).isNull();
        verify(eventPublisher).publishOrderCreated(any(Order.class));
    }

    // -------------------------------------------------------------- findById

    @Test
    void theCustomerCanReadItsOwnOrder() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThat(orderService.findById(order.getId(), user(CUSTOMER_ID, Role.CLIENTE)).id())
                .isEqualTo(order.getId());
    }

    @Test
    void anotherCustomerCannotReadTheOrder() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.findById(order.getId(), user(UUID.randomUUID(), Role.CLIENTE)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void theAssignedCourierCanReadTheOrder() {
        Order order = order(OrderStatus.COLETADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThat(orderService.findById(order.getId(), user(COURIER_ID, Role.ENTREGADOR)).id())
                .isEqualTo(order.getId());
    }

    @Test
    void anUnassignedCourierCannotReadTheOrder() {
        Order order = order(OrderStatus.COLETADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.findById(order.getId(), user(UUID.randomUUID(), Role.ENTREGADOR)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void anAdminCanReadAnyOrder() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThat(orderService.findById(order.getId(), user(UUID.randomUUID(), Role.ADMIN)).id())
                .isEqualTo(order.getId());
    }

    @Test
    void findByIdFailsForUnknownOrders() {
        UUID id = UUID.randomUUID();
        when(orderRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.findById(id, user(CUSTOMER_ID, Role.CLIENTE)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ------------------------------------------------------------------ list

    @Test
    void anAdminListsEveryOrder() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findAll(PAGE)).thenReturn(new PageImpl<>(List.of(order)));

        Page<OrderResponse> result = orderService.list(user(UUID.randomUUID(), Role.ADMIN), null, PAGE);

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void anAdminCanFilterByStatus() {
        when(orderRepository.findByStatus(OrderStatus.EM_ROTA, PAGE)).thenReturn(Page.empty());

        orderService.list(user(UUID.randomUUID(), Role.ADMIN), OrderStatus.EM_ROTA, PAGE);

        verify(orderRepository).findByStatus(OrderStatus.EM_ROTA, PAGE);
    }

    @Test
    void aCustomerOnlyListsItsOwnOrders() {
        when(orderRepository.findByCustomerId(CUSTOMER_ID, PAGE)).thenReturn(Page.empty());

        orderService.list(user(CUSTOMER_ID, Role.CLIENTE), null, PAGE);

        verify(orderRepository).findByCustomerId(CUSTOMER_ID, PAGE);
        verify(orderRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void aCustomerCanFilterItsOrdersByStatus() {
        when(orderRepository.findByCustomerIdAndStatus(CUSTOMER_ID, OrderStatus.CRIADO, PAGE))
                .thenReturn(Page.empty());

        orderService.list(user(CUSTOMER_ID, Role.CLIENTE), OrderStatus.CRIADO, PAGE);

        verify(orderRepository).findByCustomerIdAndStatus(CUSTOMER_ID, OrderStatus.CRIADO, PAGE);
    }

    @Test
    void aCourierOnlyListsTheOrdersAssignedToIt() {
        when(orderRepository.findByCourierId(COURIER_ID, PAGE)).thenReturn(Page.empty());

        orderService.list(user(COURIER_ID, Role.ENTREGADOR), null, PAGE);

        verify(orderRepository).findByCourierId(COURIER_ID, PAGE);
    }

    @Test
    void aCourierCanFilterAssignedOrdersByStatus() {
        when(orderRepository.findByCourierIdAndStatus(COURIER_ID, OrderStatus.COLETADO, PAGE))
                .thenReturn(Page.empty());

        orderService.list(user(COURIER_ID, Role.ENTREGADOR), OrderStatus.COLETADO, PAGE);

        verify(orderRepository).findByCourierIdAndStatus(COURIER_ID, OrderStatus.COLETADO, PAGE);
    }

    // ---------------------------------------------------------- updateStatus

    @Test
    void theAssignedCourierAdvancesTheOrderAndAnEventIsPublished() {
        Order order = order(OrderStatus.CRIADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        stubSaveReturnsArgument();

        OrderResponse response = orderService.updateStatus(order.getId(), OrderStatus.COLETADO,
                user(COURIER_ID, Role.ENTREGADOR));

        assertThat(response.status()).isEqualTo(OrderStatus.COLETADO);
        verify(eventPublisher).publishStatusChanged(order, OrderStatus.CRIADO);
    }

    @Test
    void theFullHappyPathIsAccepted() {
        Order order = order(OrderStatus.CRIADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        stubSaveReturnsArgument();
        AuthenticatedUser courier = user(COURIER_ID, Role.ENTREGADOR);

        orderService.updateStatus(order.getId(), OrderStatus.COLETADO, courier);
        orderService.updateStatus(order.getId(), OrderStatus.EM_ROTA, courier);
        OrderResponse delivered = orderService.updateStatus(order.getId(), OrderStatus.ENTREGUE, courier);

        assertThat(delivered.status()).isEqualTo(OrderStatus.ENTREGUE);
    }

    @Test
    void skippingAStatusIsRejectedAndNothingIsPublished() {
        Order order = order(OrderStatus.CRIADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(order.getId(), OrderStatus.EM_ROTA,
                user(COURIER_ID, Role.ENTREGADOR)))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("CRIADO -> EM_ROTA");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CRIADO);
        verify(orderRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void goingBackwardsIsRejected() {
        Order order = order(OrderStatus.EM_ROTA, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(order.getId(), OrderStatus.COLETADO,
                user(COURIER_ID, Role.ENTREGADOR)))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void deliveredOrdersCannotChangeAnymore() {
        Order order = order(OrderStatus.ENTREGUE, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(order.getId(), OrderStatus.EM_ROTA,
                user(UUID.randomUUID(), Role.ADMIN)))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void cancellationGoesThroughTheDedicatedEndpoint() {
        Order order = order(OrderStatus.CRIADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(order.getId(), OrderStatus.CANCELADO,
                user(UUID.randomUUID(), Role.ADMIN)))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("cancel endpoint");
    }

    @Test
    void aCourierThatIsNotAssignedCannotUpdateTheOrder() {
        Order order = order(OrderStatus.CRIADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(order.getId(), OrderStatus.COLETADO,
                user(UUID.randomUUID(), Role.ENTREGADOR)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void aCustomerCannotUpdateTheStatus() {
        Order order = order(OrderStatus.CRIADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(order.getId(), OrderStatus.COLETADO,
                user(CUSTOMER_ID, Role.CLIENTE)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void anAdminCanUpdateTheStatusEvenWithoutAnAssignedCourier() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        stubSaveReturnsArgument();

        OrderResponse response = orderService.updateStatus(order.getId(), OrderStatus.COLETADO,
                user(UUID.randomUUID(), Role.ADMIN));

        assertThat(response.status()).isEqualTo(OrderStatus.COLETADO);
    }

    // ----------------------------------------------------------------- cancel

    @Test
    void theCustomerCancelsAnOrderThatIsStillCriado() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        stubSaveReturnsArgument();

        OrderResponse response = orderService.cancel(order.getId(), user(CUSTOMER_ID, Role.CLIENTE));

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELADO);
        verify(eventPublisher).publishStatusChanged(order, OrderStatus.CRIADO);
    }

    @Test
    void anOrderThatWasAlreadyCollectedCannotBeCancelled() {
        Order order = order(OrderStatus.COLETADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancel(order.getId(), user(CUSTOMER_ID, Role.CLIENTE)))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("COLETADO -> CANCELADO");

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void anOrderCannotBeCancelledTwice() {
        Order order = order(OrderStatus.CANCELADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancel(order.getId(), user(CUSTOMER_ID, Role.CLIENTE)))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void anotherCustomerCannotCancelTheOrder() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancel(order.getId(), user(UUID.randomUUID(), Role.CLIENTE)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void aCourierCannotCancelTheOrder() {
        Order order = order(OrderStatus.CRIADO, COURIER_ID);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancel(order.getId(), user(COURIER_ID, Role.ENTREGADOR)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void anAdminCanCancelAnyOrderThatIsStillCriado() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        stubSaveReturnsArgument();

        assertThat(orderService.cancel(order.getId(), user(UUID.randomUUID(), Role.ADMIN)).status())
                .isEqualTo(OrderStatus.CANCELADO);
    }

    // ---------------------------------------------------------- assignCourier

    @Test
    void assignCourierStoresTheCourierOnTheOrder() {
        Order order = order(OrderStatus.CRIADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        orderService.assignCourier(order.getId(), COURIER_ID);

        assertThat(order.getCourierId()).isEqualTo(COURIER_ID);
        verify(orderRepository).save(order);
    }

    @Test
    void assignCourierIgnoresUnknownOrders() {
        UUID id = UUID.randomUUID();
        when(orderRepository.findById(id)).thenReturn(Optional.empty());

        orderService.assignCourier(id, COURIER_ID);

        verify(orderRepository, never()).save(any());
    }

    @Test
    void assignCourierIgnoresOrdersThatAreAlreadyClosed() {
        Order order = order(OrderStatus.CANCELADO, null);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        orderService.assignCourier(order.getId(), COURIER_ID);

        assertThat(order.getCourierId()).isNull();
        verify(orderRepository, never()).save(any());
    }
}
