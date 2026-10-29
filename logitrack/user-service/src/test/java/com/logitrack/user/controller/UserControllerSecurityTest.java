package com.logitrack.user.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import com.logitrack.user.config.SecurityConfig;
import com.logitrack.user.dto.RegisterUserRequest;
import com.logitrack.user.dto.UserResponse;
import com.logitrack.user.entity.Role;
import com.logitrack.user.exception.InvalidCredentialsException;
import com.logitrack.user.service.UserService;
import com.logitrack.user.support.TestTokens;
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

@WebMvcTest(controllers = {UserController.class, InternalUserController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "logitrack.jwt.secret=" + TestTokens.SECRET,
        "logitrack.jwt.issuer=" + TestTokens.ISSUER,
        "logitrack.internal.api-key=test-internal-key"
})
class UserControllerSecurityTest {

    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID CLIENT_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static UserResponse sampleUser(Role role) {
        return new UserResponse(UUID.randomUUID(), "Test", "test@logitrack.com", role, true, Instant.now());
    }

    @Test
    void requestsWithoutATokenAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void expiredTokensAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/users").header(HttpHeaders.AUTHORIZATION,
                        bearer(TestTokens.expired(ADMIN_ID, "ADMIN"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokensSignedWithAnotherSecretAreRejectedWith401() throws Exception {
        mockMvc.perform(get("/api/users").header(HttpHeaders.AUTHORIZATION,
                        bearer(TestTokens.signedWithAnotherSecret(ADMIN_ID, "ADMIN"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aClienteCannotListUsers() throws Exception {
        mockMvc.perform(get("/api/users").header(HttpHeaders.AUTHORIZATION,
                        bearer(TestTokens.forRole(CLIENT_ID, "CLIENTE"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void aClienteCannotCreateAdmins() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestTokens.forRole(CLIENT_ID, "CLIENTE")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Eve\",\"email\":\"eve@logitrack.com\",\"password\":\"secret123\","
                                + "\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAdminCanListUsers() throws Exception {
        when(userService.findAll(any(Pageable.class))).thenReturn(Page.empty());

        mockMvc.perform(get("/api/users").header(HttpHeaders.AUTHORIZATION,
                        bearer(TestTokens.forRole(ADMIN_ID, "ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void anEntregadorCannotDeactivateUsers() throws Exception {
        mockMvc.perform(delete("/api/users/{id}", UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION,
                        bearer(TestTokens.forRole(UUID.randomUUID(), "ENTREGADOR"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void registrationIsPublic() throws Exception {
        when(userService.register(any(RegisterUserRequest.class))).thenReturn(sampleUser(Role.CLIENTE));

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ana\",\"email\":\"ana@logitrack.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CLIENTE"));
    }

    @Test
    void registrationValidatesTheBody() throws Exception {
        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"nope\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anAuthenticatedUserCanReadItsOwnProfile() throws Exception {
        when(userService.findById(any(UUID.class), any())).thenReturn(sampleUser(Role.CLIENTE));

        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION,
                        bearer(TestTokens.forRole(CLIENT_ID, "CLIENTE"))))
                .andExpect(status().isOk());
    }

    @Test
    void internalEndpointsRejectRequestsWithoutTheApiKey() throws Exception {
        mockMvc.perform(post("/internal/users/authenticate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@logitrack.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void internalEndpointsRejectUserTokens() throws Exception {
        mockMvc.perform(post("/internal/users/authenticate")
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestTokens.forRole(ADMIN_ID, "ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@logitrack.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void internalAuthenticateAcceptsTheApiKey() throws Exception {
        when(userService.authenticate("ana@logitrack.com", "secret123")).thenReturn(sampleUser(Role.CLIENTE));

        mockMvc.perform(post("/internal/users/authenticate")
                        .header("X-Internal-Key", "test-internal-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@logitrack.com\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CLIENTE"));
    }

    @Test
    void internalAuthenticateAnswers401ForBadCredentials() throws Exception {
        when(userService.authenticate("ana@logitrack.com", "wrong")).thenThrow(new InvalidCredentialsException());

        mockMvc.perform(post("/internal/users/authenticate")
                        .header("X-Internal-Key", "test-internal-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@logitrack.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
    }
}
