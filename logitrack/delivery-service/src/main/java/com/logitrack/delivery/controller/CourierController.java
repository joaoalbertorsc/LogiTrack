package com.logitrack.delivery.controller;

import com.logitrack.delivery.dto.AvailabilityRequest;
import com.logitrack.delivery.dto.CourierResponse;
import com.logitrack.delivery.security.AuthenticatedUser;
import com.logitrack.delivery.service.CourierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/couriers")
@Tag(name = "Couriers")
public class CourierController {

    private final CourierService courierService;

    public CourierController(CourierService courierService) {
        this.courierService = courierService;
    }

    @PutMapping("/me/availability")
    @PreAuthorize("hasRole('ENTREGADOR')")
    @Operation(summary = "Go online or offline (ENTREGADOR)",
            description = "Registers the courier on first use. Going online makes the courier eligible for new "
                    + "deliveries and immediately picks up deliveries that were waiting for a courier.")
    public CourierResponse setAvailability(@Valid @RequestBody AvailabilityRequest request,
                                           @AuthenticationPrincipal Jwt jwt) {
        return courierService.setAvailability(AuthenticatedUser.from(jwt), request.available());
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('ENTREGADOR')")
    @Operation(summary = "Get the calling courier (ENTREGADOR)")
    public CourierResponse me(@AuthenticationPrincipal Jwt jwt) {
        return courierService.getCurrent(AuthenticatedUser.from(jwt));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List couriers (ADMIN)")
    public Page<CourierResponse> list(
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return courierService.list(pageable);
    }
}
