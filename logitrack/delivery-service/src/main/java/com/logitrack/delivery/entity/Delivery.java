package com.logitrack.delivery.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "deliveries")
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "order_id", nullable = false, unique = true, updatable = false)
    private UUID orderId;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "courier_id")
    private UUID courierId;

    @Column(name = "pickup_address", length = 300)
    private String pickupAddress;

    @Column(name = "delivery_address", length = 300)
    private String deliveryAddress;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    protected Delivery() {
    }

    private Delivery(UUID orderId, UUID customerId, String pickupAddress, String deliveryAddress,
                     DeliveryStatus status, Instant now) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.pickupAddress = pickupAddress;
        this.deliveryAddress = deliveryAddress;
        this.status = status;
        this.createdAt = now;
    }

    public static Delivery pending(UUID orderId, UUID customerId, String pickupAddress, String deliveryAddress,
                                   Instant now) {
        return new Delivery(orderId, customerId, pickupAddress, deliveryAddress,
                DeliveryStatus.PENDING_ASSIGNMENT, now);
    }

    /**
     * Records a cancellation that arrived before the matching {@code order-created} event (the two topics have
     * no ordering guarantee between them). The late creation event is then ignored because the order is known.
     */
    public static Delivery cancelledBeforeCreation(UUID orderId, UUID customerId, Instant now) {
        Delivery delivery = new Delivery(orderId, customerId, null, null, DeliveryStatus.CANCELLED, now);
        delivery.closedAt = now;
        return delivery;
    }

    public void assignTo(UUID courierId, Instant now) {
        this.courierId = courierId;
        this.status = DeliveryStatus.ASSIGNED;
        this.assignedAt = now;
    }

    public void close(DeliveryStatus finalStatus, Instant now) {
        this.status = finalStatus;
        this.closedAt = now;
    }

    public boolean isOpen() {
        return status == DeliveryStatus.PENDING_ASSIGNMENT || status == DeliveryStatus.ASSIGNED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public UUID getCourierId() {
        return courierId;
    }

    public String getPickupAddress() {
        return pickupAddress;
    }

    public String getDeliveryAddress() {
        return deliveryAddress;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }
}
