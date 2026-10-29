package com.logitrack.delivery.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A courier that works with the delivery-service. The id is the user id from the JWT {@code sub} claim,
 * so couriers are registered by going online for the first time.
 */
@Entity
@Table(name = "couriers")
public class Courier {

    @Id
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CourierStatus status;

    @Column(name = "active_deliveries", nullable = false)
    private int activeDeliveries;

    /** Used to break ties between equally loaded couriers: the one waiting longest goes first. */
    @Column(name = "last_assigned_at", nullable = false)
    private Instant lastAssignedAt;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Courier() {
    }

    public Courier(UUID id, String name, Instant now) {
        this.id = id;
        this.name = name;
        this.status = CourierStatus.UNAVAILABLE;
        this.lastAssignedAt = now;
        this.createdAt = now;
    }

    public void goOnline() {
        this.status = CourierStatus.AVAILABLE;
    }

    public void goOffline() {
        this.status = CourierStatus.UNAVAILABLE;
    }

    public void registerAssignment(Instant now) {
        this.activeDeliveries++;
        this.lastAssignedAt = now;
    }

    public void releaseDelivery() {
        if (activeDeliveries > 0) {
            this.activeDeliveries--;
        }
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public CourierStatus getStatus() {
        return status;
    }

    public int getActiveDeliveries() {
        return activeDeliveries;
    }

    public Instant getLastAssignedAt() {
        return lastAssignedAt;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
