package com.logitrack.user.dto;

import jakarta.validation.constraints.NotBlank;

public record CredentialsRequest(@NotBlank String email, @NotBlank String password) {
}
