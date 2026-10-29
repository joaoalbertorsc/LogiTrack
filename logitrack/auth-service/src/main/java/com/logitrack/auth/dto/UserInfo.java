package com.logitrack.auth.dto;

import java.util.UUID;

/**
 * Identity returned by the user-service once credentials were verified.
 */
public record UserInfo(UUID id, String name, String email, String role) {
}
