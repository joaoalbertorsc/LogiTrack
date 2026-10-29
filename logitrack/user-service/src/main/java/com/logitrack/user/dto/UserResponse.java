package com.logitrack.user.dto;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.user.entity.Role;
import com.logitrack.user.entity.User;

public record UserResponse(UUID id, String name, String email, Role role, boolean active, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.isActive(),
                user.getCreatedAt());
    }
}
