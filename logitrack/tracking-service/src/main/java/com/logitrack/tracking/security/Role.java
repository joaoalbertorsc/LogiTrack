package com.logitrack.tracking.security;

/**
 * Roles defined by the LogiTrack specification, carried in the JWT {@code roles} claim.
 */
public enum Role {
    ADMIN,
    CLIENTE,
    ENTREGADOR
}
