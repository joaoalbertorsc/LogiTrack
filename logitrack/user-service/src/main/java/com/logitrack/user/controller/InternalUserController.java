package com.logitrack.user.controller;

import java.util.UUID;

import com.logitrack.user.dto.CredentialsRequest;
import com.logitrack.user.dto.UserResponse;
import com.logitrack.user.service.UserService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service endpoints used by the auth-service. Protected by the {@code X-Internal-Key}
 * header and intentionally left out of the public API documentation.
 */
@Hidden
@RestController
@RequestMapping("/internal/users")
public class InternalUserController {

    private final UserService userService;

    public InternalUserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/authenticate")
    public UserResponse authenticate(@Valid @RequestBody CredentialsRequest request) {
        return userService.authenticate(request.email(), request.password());
    }

    @GetMapping("/{id}")
    public UserResponse findActive(@PathVariable UUID id) {
        return userService.findActiveById(id);
    }
}
