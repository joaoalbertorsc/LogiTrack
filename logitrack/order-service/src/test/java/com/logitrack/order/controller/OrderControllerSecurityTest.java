package com.logitrack.order.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.order.config.SecurityConfig;
import com.logitrack.order.dto.CreateOrderRequest;
import com.logitrack.order.dto.OrderResponse;
import com.logitrack.order.entity.OrderStatus;
import com.logitrack.order.exception.ForbiddenOperationException;
import com.logitrack.order.exception.InvalidStatusTransitionException;
import com.logitrack.order.exception.ResourceNotFoundException;
import com.logitrack.order.security.AuthenticatedUser;
import com.logitrack.order.service.OrderService;
import com.logitrack.order.support.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OrderController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "logitrack.jwt.secret=" + TestTokens.SECRET,
        "logitrack.jwt.issuer=" + TestTokens.ISSUER
})
class OrderControllerSecurityTest {

    private static final UUID CUSTOMER_ID = UUID.randomUUID();
    private static final UUID COURIER_ID = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final String VALID_BODY = """
            {"description":"Box of books","pickupAddress":"Rua A, 10","deliveryAddress":"Rua B, 20",
             "recipientName":"Maria"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    private static String bearer(UUID userId, String role) {
        return "Bearer " + TestTokens.forRole(userId, role);
    }

    private static OrderResponse sampleOrder(OrderStatus status) {
        return new OrderResponse(ORDER_ID, CUSTOMER_ID, COURIER_ID, "Box of books", "Rua A, 10", "Rua B, 20",
                "Maria", status, Instant.now(), Instant.now());
    }

    @Test
    void requestsWithoutATokenAreRejectedWith401() throws Exception {
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void expiredTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/orders/{id}", ORDER_ID).header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + TestTokens.expired(CUSTOMER_ID, "CLIENTE")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void forgedTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/orders/{id}", ORDER_ID).header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + TestTokens.signedWithAnotherSecret(CUSTOMER_ID, "ADMIN")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/orders/{id}", ORDER_ID).header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aClienteCanCreateAnOrder() throws Exception {
        when(orderService.create(any(CreateOrderRequest.class), any(AuthenticatedUser.class)))
                .thenReturn(sampleOrder(OrderStatus.CRIADO));

        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER_ID, "CLIENTE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, org.hamcrest.Matchers.endsWith("/api/orders/" + ORDER_ID)))
                .andExpect(jsonPath("$.status").value("CRIADO"));
    }

    @Test
    void anEntregadorCannotCreateAnOrder() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void creatingAnOrderValidatesTheBody() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER_ID, "CLIENTE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").isArray());
    }

    @Test
    void aClienteCannotChangeTheStatus() throws Exception {
        mockMvc.perform(patch("/api/orders/{id}/status", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER_ID, "CLIENTE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COLETADO\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anEntregadorCanChangeTheStatus() throws Exception {
        when(orderService.updateStatus(eq(ORDER_ID), eq(OrderStatus.COLETADO), any(AuthenticatedUser.class)))
                .thenReturn(sampleOrder(OrderStatus.COLETADO));

        mockMvc.perform(patch("/api/orders/{id}/status", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COLETADO\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COLETADO"));
    }

    @Test
    void invalidTransitionsAnswer409() throws Exception {
        when(orderService.updateStatus(eq(ORDER_ID), eq(OrderStatus.ENTREGUE), any(AuthenticatedUser.class)))
                .thenThrow(new InvalidStatusTransitionException(OrderStatus.CRIADO, OrderStatus.ENTREGUE));

        mockMvc.perform(patch("/api/orders/{id}/status", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ENTREGUE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Invalid status transition: CRIADO -> ENTREGUE"));
    }

    @Test
    void unknownStatusValuesAnswer400() throws Exception {
        mockMvc.perform(patch("/api/orders/{id}/status", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"TELEPORTED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anEntregadorCannotCancelAnOrder() throws Exception {
        mockMvc.perform(post("/api/orders/{id}/cancel", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void aClienteCanCancelAnOrder() throws Exception {
        when(orderService.cancel(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenReturn(sampleOrder(OrderStatus.CANCELADO));

        mockMvc.perform(post("/api/orders/{id}/cancel", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER_ID, "CLIENTE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"));
    }

    @Test
    void ownershipViolationsReportedByTheServiceAnswer403() throws Exception {
        when(orderService.findById(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenThrow(new ForbiddenOperationException("You do not have access to this order"));

        mockMvc.perform(get("/api/orders/{id}", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER_ID, "CLIENTE")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have access to this order"));
    }

    @Test
    void unknownOrdersAnswer404() throws Exception {
        when(orderService.findById(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenThrow(new ResourceNotFoundException("Order not found: " + ORDER_ID));

        mockMvc.perform(get("/api/orders/{id}", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER_ID, "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void listingIsAvailableToEveryRole() throws Exception {
        when(orderService.list(any(AuthenticatedUser.class), any(), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/orders").header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER_ID, "CLIENTE")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders").header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/orders").header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isOk());
    }
}
