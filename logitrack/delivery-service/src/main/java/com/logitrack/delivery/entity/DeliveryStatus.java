package com.logitrack.delivery.entity;

public enum DeliveryStatus {
    /** The order exists but no courier had capacity yet. */
    PENDING_ASSIGNMENT,
    /** A courier is responsible for the order. */
    ASSIGNED,
    /** The order was delivered. */
    COMPLETED,
    /** The order was cancelled before being delivered. */
    CANCELLED
}
