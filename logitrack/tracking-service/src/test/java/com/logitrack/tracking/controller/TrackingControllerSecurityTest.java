package com.logitrack.tracking.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.logitrack.tracking.config.SecurityConfig;
import com.logitrack.tracking.dto.TrackingEventResponse;
import com.logitrack.tracking.dto.TrackingHistoryResponse;
import com.logitrack.tracking.entity.TrackingEventType;
import com.logitrack.tracking.exception.ForbiddenOperationException;
import com.logitrack.tracking.exception.ResourceNotFoundException;
import com.logitrack.tracking.security.AuthenticatedUser;
import com.logitrack.tracking.service.TrackingService;
import com.logitrack.tracking.support.TestTokens;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TrackingController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "logitrack.jwt.secret=" + TestTokens.SECRET,
        "logitrack.jwt.issuer=" + TestTokens.ISSUER
})
class TrackingControllerSecurityTest {

    private static final UUID ORDER_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TrackingService trackingService;

    private static String bearer(String role) {
        return "Bearer " + TestTokens.forRole(UUID.randomUUID(), role);
    }

    @Test
    void requestsWithoutATokenAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/tracking/{orderId}", ORDER_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void expiredTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/tracking/{orderId}", ORDER_ID).header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + TestTokens.expired(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void forgedTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/tracking/{orderId}", ORDER_ID).header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + TestTokens.signedWithAnotherSecret(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokensWithoutAKnownRoleAreRejectedWith403() throws Exception {
        mockMvc.perform(get("/api/tracking/{orderId}", ORDER_ID).header(HttpHeaders.AUTHORIZATION,
                        bearer("SUPERUSER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void everyKnownRoleCanReachTheEndpoint() throws Exception {
        when(trackingService.getHistory(eq(ORDER_ID), any(AuthenticatedUser.class))).thenReturn(
                new TrackingHistoryResponse(ORDER_ID, "CRIADO", List.of(new TrackingEventResponse(
                        UUID.randomUUID(), TrackingEventType.ORDER_CREATED, "Order created", null, "CRIADO", null,
                        Instant.parse("2026-01-01T10:00:00Z")))));

        for (String role : List.of("ADMIN", "CLIENTE", "ENTREGADOR")) {
            mockMvc.perform(get("/api/tracking/{orderId}", ORDER_ID).header(HttpHeaders.AUTHORIZATION, bearer(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentStatus").value("CRIADO"))
                    .andExpect(jsonPath("$.events[0].type").value("ORDER_CREATED"));
        }
    }

    @Test
    void unknownOrdersAnswer404() throws Exception {
        when(trackingService.getHistory(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenThrow(new ResourceNotFoundException("No tracking history for order " + ORDER_ID));

        mockMvc.perform(get("/api/tracking/{orderId}", ORDER_ID).header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void ordersOfOtherUsersAnswer403() throws Exception {
        when(trackingService.getHistory(eq(ORDER_ID), any(AuthenticatedUser.class)))
                .thenThrow(new ForbiddenOperationException("You do not have access to this order's history"));

        mockMvc.perform(get("/api/tracking/{orderId}", ORDER_ID).header(HttpHeaders.AUTHORIZATION, bearer("CLIENTE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void malformedOrderIdsAnswer400() throws Exception {
        mockMvc.perform(get("/api/tracking/not-a-uuid").header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")))
                .andExpect(status().isBadRequest());
    }
}
