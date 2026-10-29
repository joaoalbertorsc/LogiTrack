package com.logitrack.order.service;

import java.util.Optional;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final OrderEventPublisher eventPublisher;

    public OrderService(OrderRepository orderRepository, OrderEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public OrderResponse create(CreateOrderRequest request, AuthenticatedUser caller) {
        Order order = new Order(caller.id(), request.description().trim(), request.pickupAddress().trim(),
                request.deliveryAddress().trim(), request.recipientName().trim());
        Order saved = orderRepository.save(order);
        eventPublisher.publishOrderCreated(saved);
        return OrderResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public OrderResponse findById(UUID orderId, AuthenticatedUser caller) {
        Order order = getOrder(orderId);
        boolean owner = order.getCustomerId().equals(caller.id());
        boolean assignedCourier = caller.id().equals(order.getCourierId());
        if (!caller.isAdmin()
                && !(caller.hasRole(Role.CLIENTE) && owner)
                && !(caller.hasRole(Role.ENTREGADOR) && assignedCourier)) {
            throw new ForbiddenOperationException("You do not have access to this order");
        }
        return OrderResponse.from(order);
    }

    /**
     * Lists the orders the caller is allowed to see: everything for ADMIN, own orders for CLIENTE and
     * assigned orders for ENTREGADOR.
     */
    @Transactional(readOnly = true)
    public Page<OrderResponse> list(AuthenticatedUser caller, OrderStatus status, Pageable pageable) {
        Page<Order> orders;
        if (caller.isAdmin()) {
            orders = status == null
                    ? orderRepository.findAll(pageable)
                    : orderRepository.findByStatus(status, pageable);
        } else if (caller.hasRole(Role.CLIENTE)) {
            orders = status == null
                    ? orderRepository.findByCustomerId(caller.id(), pageable)
                    : orderRepository.findByCustomerIdAndStatus(caller.id(), status, pageable);
        } else if (caller.hasRole(Role.ENTREGADOR)) {
            orders = status == null
                    ? orderRepository.findByCourierId(caller.id(), pageable)
                    : orderRepository.findByCourierIdAndStatus(caller.id(), status, pageable);
        } else {
            throw new ForbiddenOperationException("Your role cannot list orders");
        }
        return orders.map(OrderResponse::from);
    }

    /**
     * Moves an order forward (COLETADO, EM_ROTA, ENTREGUE). Only the assigned courier or an admin may do it.
     */
    @Transactional
    public OrderResponse updateStatus(UUID orderId, OrderStatus target, AuthenticatedUser caller) {
        Order order = getOrder(orderId);

        boolean assignedCourier = caller.hasRole(Role.ENTREGADOR) && caller.id().equals(order.getCourierId());
        if (!caller.isAdmin() && !assignedCourier) {
            throw new ForbiddenOperationException("Only the assigned courier or an administrator can update this order");
        }
        if (target == OrderStatus.CANCELADO) {
            throw new InvalidStatusTransitionException("Use the cancel endpoint to cancel an order");
        }

        OrderStatus previous = order.getStatus();
        order.transitionTo(target);
        Order saved = orderRepository.save(order);
        eventPublisher.publishStatusChanged(saved, previous);
        log.info("Order {} moved from {} to {} by {}", orderId, previous, target, caller.id());
        return OrderResponse.from(saved);
    }

    /**
     * Cancels an order. Allowed for the customer that placed it (or an admin) while it is still CRIADO.
     */
    @Transactional
    public OrderResponse cancel(UUID orderId, AuthenticatedUser caller) {
        Order order = getOrder(orderId);

        boolean owner = caller.hasRole(Role.CLIENTE) && order.getCustomerId().equals(caller.id());
        if (!caller.isAdmin() && !owner) {
            throw new ForbiddenOperationException("Only the customer who placed the order or an administrator can cancel it");
        }

        OrderStatus previous = order.getStatus();
        order.transitionTo(OrderStatus.CANCELADO);
        Order saved = orderRepository.save(order);
        eventPublisher.publishStatusChanged(saved, previous);
        log.info("Order {} cancelled by {}", orderId, caller.id());
        return OrderResponse.from(saved);
    }

    /**
     * Stores the courier chosen by the delivery-service. Idempotent, so redelivered events are harmless.
     */
    @Transactional
    public void assignCourier(UUID orderId, UUID courierId) {
        Optional<Order> found = orderRepository.findById(orderId);
        if (found.isEmpty()) {
            log.warn("Ignoring courier assignment for unknown order {}", orderId);
            return;
        }
        Order order = found.get();
        if (order.getStatus().isTerminal()) {
            log.info("Ignoring courier assignment for order {} because it is already {}", orderId, order.getStatus());
            return;
        }
        order.assignCourier(courierId);
        orderRepository.save(order);
    }

    private Order getOrder(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
    }
}
