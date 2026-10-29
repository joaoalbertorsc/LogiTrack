package com.logitrack.delivery.security;

/**
 * Roles defined by the LogiTrack specification, carried in the JWT {@code roles} claim.
 */
public enum Role {
    ADMIN,
    CLIENTE,
    ENTREGADOR
}
