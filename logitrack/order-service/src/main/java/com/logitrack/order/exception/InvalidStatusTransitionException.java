package com.logitrack.order.exception;

import com.logitrack.order.entity.OrderStatus;

public class InvalidStatusTransitionException extends RuntimeException {

    public InvalidStatusTransitionException(OrderStatus from, OrderStatus to) {
        super("Invalid status transition: " + from + " -> " + to);
    }

    public InvalidStatusTransitionException(String message) {
        super(message);
    }
}
