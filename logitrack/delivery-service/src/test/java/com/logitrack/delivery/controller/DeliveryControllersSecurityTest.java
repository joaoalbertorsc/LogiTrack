package com.logitrack.delivery.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.delivery.config.SecurityConfig;
import com.logitrack.delivery.dto.CourierResponse;
import com.logitrack.delivery.dto.DeliveryResponse;
import com.logitrack.delivery.entity.CourierStatus;
import com.logitrack.delivery.entity.DeliveryStatus;
import com.logitrack.delivery.exception.ForbiddenOperationException;
import com.logitrack.delivery.exception.ResourceNotFoundException;
import com.logitrack.delivery.security.AuthenticatedUser;
import com.logitrack.delivery.service.CourierService;
import com.logitrack.delivery.service.DeliveryService;
import com.logitrack.delivery.support.TestTokens;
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

@WebMvcTest(controllers = {CourierController.class, DeliveryController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "logitrack.jwt.secret=" + TestTokens.SECRET,
        "logitrack.jwt.issuer=" + TestTokens.ISSUER
})
class DeliveryControllersSecurityTest {

    private static final UUID COURIER_ID = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CourierService courierService;

    @MockitoBean
    private DeliveryService deliveryService;

    private static String bearer(UUID userId, String role) {
        return "Bearer " + TestTokens.forRole(userId, role);
    }

    @Test
    void requestsWithoutATokenAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/deliveries"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void expiredTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/deliveries").header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + TestTokens.expired(COURIER_ID, "ENTREGADOR")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void forgedTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/deliveries").header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + TestTokens.signedWithAnotherSecret(COURIER_ID, "ADMIN")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aClienteCannotListDeliveries() throws Exception {
        mockMvc.perform(get("/api/deliveries").header(HttpHeaders.AUTHORIZATION,
                        bearer(UUID.randomUUID(), "CLIENTE")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void anEntregadorCanListDeliveries() throws Exception {
        when(deliveryService.list(any(AuthenticatedUser.class), any(), any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/deliveries").header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR")))
                .andExpect(status().isOk());
    }

    @Test
    void deliveryLookupByOrderReportsOwnershipViolationsAs403() throws Exception {
        when(deliveryService.findByOrderId(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenThrow(new ForbiddenOperationException("You do not have access to this delivery"));

        mockMvc.perform(get("/api/deliveries/order/{orderId}", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void deliveryLookupByOrderReportsUnknownOrdersAs404() throws Exception {
        when(deliveryService.findByOrderId(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenThrow(new ResourceNotFoundException("Delivery not found for order " + ORDER_ID));

        mockMvc.perform(get("/api/deliveries/order/{orderId}", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void deliveryLookupByOrderReturnsTheDelivery() throws Exception {
        when(deliveryService.findByOrderId(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenReturn(new DeliveryResponse(UUID.randomUUID(), ORDER_ID, UUID.randomUUID(), COURIER_ID,
                        "Rua A, 10", "Rua B, 20", DeliveryStatus.ASSIGNED, Instant.now(), Instant.now(), null));

        mockMvc.perform(get("/api/deliveries/order/{orderId}", ORDER_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void onlyAnEntregadorCanChangeItsAvailability() throws Exception {
        mockMvc.perform(put("/api/couriers/me/availability")
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "CLIENTE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"available\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/couriers/me/availability")
                        .header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"available\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anEntregadorCanGoOnline() throws Exception {
        when(courierService.setAvailability(any(AuthenticatedUser.class), eq(true)))
                .thenReturn(new CourierResponse(COURIER_ID, "Rui", CourierStatus.AVAILABLE, 0, Instant.now()));

        mockMvc.perform(put("/api/couriers/me/availability")
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"available\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    void theAvailabilityFlagIsRequired() throws Exception {
        mockMvc.perform(put("/api/couriers/me/availability")
                        .header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listingCouriersIsRestrictedToAdmins() throws Exception {
        when(courierService.list(any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/couriers").header(HttpHeaders.AUTHORIZATION, bearer(COURIER_ID, "ENTREGADOR")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/couriers").header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isOk());
    }
}
