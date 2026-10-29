package com.logitrack.user.controller;

import java.util.UUID;

import com.logitrack.user.dto.CreateUserRequest;
import com.logitrack.user.dto.RegisterUserRequest;
import com.logitrack.user.dto.UpdateRoleRequest;
import com.logitrack.user.dto.UserResponse;
import com.logitrack.user.security.AuthenticatedUser;
import com.logitrack.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@Tag(name = "Users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements
    @Operation(summary = "Self-register as a CLIENTE (public)")
    public UserResponse register(@Valid @RequestBody RegisterUserRequest request) {
        return userService.register(request);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a user with any role (ADMIN only)")
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        return userService.create(request);
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List users (ADMIN only)")
    public Page<UserResponse> list(
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return userService.findAll(pageable);
    }

    @GetMapping("/me")
    @Operation(summary = "Get the authenticated user")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        AuthenticatedUser caller = AuthenticatedUser.from(jwt);
        return userService.findById(caller.id(), caller);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a user (ADMIN, or the user itself)")
    public UserResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return userService.findById(id, AuthenticatedUser.from(jwt));
    }

    @PatchMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Change the role of a user (ADMIN only)")
    public UserResponse changeRole(@PathVariable UUID id, @Valid @RequestBody UpdateRoleRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        return userService.changeRole(id, request.role(), AuthenticatedUser.from(jwt));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Deactivate a user (ADMIN only)",
            description = "Soft delete: the account is kept but can no longer log in.")
    public void deactivate(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        userService.deactivate(id, AuthenticatedUser.from(jwt));
    }
}
