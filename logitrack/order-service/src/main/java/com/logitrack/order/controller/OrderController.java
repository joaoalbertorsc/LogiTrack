package com.logitrack.order.controller;

import java.net.URI;
import java.util.UUID;

import com.logitrack.order.dto.CreateOrderRequest;
import com.logitrack.order.dto.OrderResponse;
import com.logitrack.order.dto.UpdateStatusRequest;
import com.logitrack.order.entity.OrderStatus;
import com.logitrack.order.security.AuthenticatedUser;
import com.logitrack.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('CLIENTE', 'ADMIN')")
    @Operation(summary = "Create an order (CLIENTE or ADMIN)",
            description = "The order starts as CRIADO and an `order-created` event is published to Kafka.")
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        OrderResponse created = orderService.create(request, AuthenticatedUser.from(jwt));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'CLIENTE', 'ENTREGADOR')")
    @Operation(summary = "List orders visible to the caller",
            description = "ADMIN sees every order, CLIENTE their own, ENTREGADOR the ones assigned to them.")
    public Page<OrderResponse> list(
            @RequestParam(required = false) OrderStatus status,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable,
            @AuthenticationPrincipal Jwt jwt) {
        return orderService.list(AuthenticatedUser.from(jwt), status, pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'CLIENTE', 'ENTREGADOR')")
    @Operation(summary = "Get an order (ADMIN, its customer or its assigned courier)")
    public OrderResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return orderService.findById(id, AuthenticatedUser.from(jwt));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ENTREGADOR', 'ADMIN')")
    @Operation(summary = "Advance the order status (assigned ENTREGADOR or ADMIN)",
            description = "Allowed sequence: CRIADO -> COLETADO -> EM_ROTA -> ENTREGUE. "
                    + "Any other transition returns 409.")
    public OrderResponse updateStatus(@PathVariable UUID id, @Valid @RequestBody UpdateStatusRequest request,
                                      @AuthenticationPrincipal Jwt jwt) {
        return orderService.updateStatus(id, request.status(), AuthenticatedUser.from(jwt));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('CLIENTE', 'ADMIN')")
    @Operation(summary = "Cancel an order (its CLIENTE or ADMIN)",
            description = "Only orders still in CRIADO can be cancelled; otherwise 409.")
    public OrderResponse cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return orderService.cancel(id, AuthenticatedUser.from(jwt));
    }
}
