package com.logitrack.tracking.controller;

import java.util.UUID;

import com.logitrack.tracking.dto.TrackingHistoryResponse;
import com.logitrack.tracking.security.AuthenticatedUser;
import com.logitrack.tracking.service.TrackingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tracking")
@Tag(name = "Tracking")
public class TrackingController {

    private final TrackingService trackingService;

    public TrackingController(TrackingService trackingService) {
        this.trackingService = trackingService;
    }

    @GetMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'CLIENTE', 'ENTREGADOR')")
    @Operation(summary = "Get the event history of an order",
            description = "ADMIN can read any order, CLIENTE the orders they placed and ENTREGADOR the orders "
                    + "assigned to them. Events are returned oldest first.")
    public TrackingHistoryResponse getHistory(@PathVariable UUID orderId, @AuthenticationPrincipal Jwt jwt) {
        return trackingService.getHistory(orderId, AuthenticatedUser.from(jwt));
    }
}
