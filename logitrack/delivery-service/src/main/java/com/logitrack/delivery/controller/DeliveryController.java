package com.logitrack.delivery.controller;

import java.util.UUID;

import com.logitrack.delivery.dto.DeliveryResponse;
import com.logitrack.delivery.entity.DeliveryStatus;
import com.logitrack.delivery.security.AuthenticatedUser;
import com.logitrack.delivery.service.DeliveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/deliveries")
@Tag(name = "Deliveries")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ENTREGADOR')")
    @Operation(summary = "List deliveries (ADMIN: all, ENTREGADOR: assigned to them)")
    public Page<DeliveryResponse> list(
            @RequestParam(required = false) DeliveryStatus status,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable,
            @AuthenticationPrincipal Jwt jwt) {
        return deliveryService.list(AuthenticatedUser.from(jwt), status, pageable);
    }

    @GetMapping("/order/{orderId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ENTREGADOR')")
    @Operation(summary = "Get the delivery of an order (ADMIN or its assigned ENTREGADOR)")
    public DeliveryResponse getByOrder(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt jwt) {
        return deliveryService.findByOrderId(orderId, AuthenticatedUser.from(jwt));
    }
}
