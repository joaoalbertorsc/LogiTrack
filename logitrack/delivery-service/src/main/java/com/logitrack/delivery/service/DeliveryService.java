package com.logitrack.delivery.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates deliveries from order events and assigns them to couriers. A courier is picked among the available
 * ones with the lowest number of open deliveries; when nobody has capacity the delivery waits in
 * PENDING_ASSIGNMENT and is assigned (oldest first) as soon as capacity appears.
 */
@Service
public class DeliveryService {

    static final String ORDER_DELIVERED = "ENTREGUE";
    static final String ORDER_CANCELLED = "CANCELADO";

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final DeliveryRepository deliveryRepository;
    private final CourierRepository courierRepository;
    private final DeliveryEventPublisher eventPublisher;
    private final DeliveryProperties properties;
    private final Clock clock;

    public DeliveryService(DeliveryRepository deliveryRepository, CourierRepository courierRepository,
                           DeliveryEventPublisher eventPublisher, DeliveryProperties properties, Clock clock) {
        this.deliveryRepository = deliveryRepository;
        this.courierRepository = courierRepository;
        this.eventPublisher = eventPublisher;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Reacts to {@code order-created}: registers the delivery and tries to assign a courier right away.
     * Redelivered events are ignored.
     */
    @Transactional
    public void handleOrderCreated(OrderCreatedEvent event) {
        if (deliveryRepository.existsByOrderId(event.orderId())) {
            log.info("Delivery for order {} already exists, ignoring duplicate order-created", event.orderId());
            return;
        }
        Delivery delivery = deliveryRepository.save(Delivery.pending(event.orderId(), event.customerId(),
                event.pickupAddress(), event.deliveryAddress(), clock.instant()));
        if (!tryAssign(delivery)) {
            log.info("No courier available for order {}, delivery is pending", event.orderId());
        }
    }

    /**
     * Reacts to {@code order-status-changed}: delivered or cancelled orders close their delivery and free the
     * courier, which may let a waiting delivery be assigned.
     */
    @Transactional
    public void handleOrderStatusChanged(OrderStatusChangedEvent event) {
        String newStatus = event.newStatus();
        if (ORDER_CANCELLED.equals(newStatus)) {
            Optional<Delivery> existing = deliveryRepository.findByOrderId(event.orderId());
            if (existing.isPresent()) {
                close(existing.get(), DeliveryStatus.CANCELLED);
            } else {
                // The cancellation overtook order-created; remember it so the late creation event is ignored.
                deliveryRepository.save(Delivery.cancelledBeforeCreation(event.orderId(), event.customerId(),
                        clock.instant()));
                log.info("Order {} was cancelled before its delivery was created", event.orderId());
                return;
            }
        } else if (ORDER_DELIVERED.equals(newStatus)) {
            Optional<Delivery> existing = deliveryRepository.findByOrderId(event.orderId());
            if (existing.isEmpty()) {
                log.warn("Order {} was delivered but has no delivery record", event.orderId());
                return;
            }
            close(existing.get(), DeliveryStatus.COMPLETED);
        } else {
            return;
        }
        assignPending();
    }

    /**
     * Assigns waiting deliveries, oldest first, until no courier has capacity left.
     *
     * @return how many deliveries were assigned
     */
    @Transactional
    public int assignPending() {
        int assigned = 0;
        for (Delivery delivery : deliveryRepository.findByStatusOrderByCreatedAtAsc(DeliveryStatus.PENDING_ASSIGNMENT)) {
            if (!tryAssign(delivery)) {
                break;
            }
            assigned++;
        }
        return assigned;
    }

    /**
     * ADMIN sees every delivery, ENTREGADOR only the ones assigned to them.
     */
    @Transactional(readOnly = true)
    public Page<DeliveryResponse> list(AuthenticatedUser caller, DeliveryStatus status, Pageable pageable) {
        Page<Delivery> deliveries;
        if (caller.isAdmin()) {
            deliveries = status == null
                    ? deliveryRepository.findAll(pageable)
                    : deliveryRepository.findByStatus(status, pageable);
        } else if (caller.hasRole(Role.ENTREGADOR)) {
            deliveries = status == null
                    ? deliveryRepository.findByCourierId(caller.id(), pageable)
                    : deliveryRepository.findByCourierIdAndStatus(caller.id(), status, pageable);
        } else {
            throw new ForbiddenOperationException("Your role cannot list deliveries");
        }
        return deliveries.map(DeliveryResponse::from);
    }

    @Transactional(readOnly = true)
    public DeliveryResponse findByOrderId(UUID orderId, AuthenticatedUser caller) {
        Delivery delivery = deliveryRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found for order " + orderId));
        boolean assignedCourier = caller.hasRole(Role.ENTREGADOR) && caller.id().equals(delivery.getCourierId());
        if (!caller.isAdmin() && !assignedCourier) {
            throw new ForbiddenOperationException("You do not have access to this delivery");
        }
        return DeliveryResponse.from(delivery);
    }

    private boolean tryAssign(Delivery delivery) {
        Optional<Courier> candidate = courierRepository.findNextAssignable(properties.maxActiveDeliveries());
        if (candidate.isEmpty()) {
            return false;
        }
        Courier courier = candidate.get();
        Instant now = clock.instant();
        courier.registerAssignment(now);
        delivery.assignTo(courier.getId(), now);
        courierRepository.save(courier);
        deliveryRepository.save(delivery);
        eventPublisher.publishDeliveryAssigned(delivery);
        log.info("Order {} assigned to courier {}", delivery.getOrderId(), courier.getId());
        return true;
    }

    private void close(Delivery delivery, DeliveryStatus finalStatus) {
        if (!delivery.isOpen()) {
            return;
        }
        if (delivery.getStatus() == DeliveryStatus.ASSIGNED) {
            courierRepository.findByIdForUpdate(delivery.getCourierId()).ifPresent(courier -> {
                courier.releaseDelivery();
                courierRepository.save(courier);
            });
        }
        delivery.close(finalStatus, clock.instant());
        deliveryRepository.save(delivery);
        log.info("Delivery of order {} closed as {}", delivery.getOrderId(), finalStatus);
    }
}
