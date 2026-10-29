package com.logitrack.user.entity;

/**
 * Roles are defined by the LogiTrack specification and are embedded in the JWT {@code roles} claim.
 */
public enum Role {
    ADMIN,
    CLIENTE,
    ENTREGADOR
}
