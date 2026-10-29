package com.logitrack.delivery.messaging;

/**
 * Names of the Kafka topics that form the contract between LogiTrack services.
 */
public final class KafkaTopics {

    /** Published by order-service when an order is placed. */
    public static final String ORDER_CREATED = "order-created";

    /** Published by order-service on every status change, including cancellation. */
    public static final String ORDER_STATUS_CHANGED = "order-status-changed";

    /** Published by delivery-service when a courier is assigned to an order. */
    public static final String DELIVERY_ASSIGNED = "delivery-assigned";

    private KafkaTopics() {
    }
}
