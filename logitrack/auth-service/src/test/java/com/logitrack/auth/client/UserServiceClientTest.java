package com.logitrack.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.Optional;
import java.util.UUID;

import com.logitrack.auth.config.UserServiceProperties;
import com.logitrack.auth.dto.UserInfo;
import com.logitrack.auth.exception.UserServiceUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class UserServiceClientTest {

    private static final UUID USER_ID = UUID.fromString("3f2b1c0e-7a4d-4a52-9d57-1f3c2b6a9e10");
    private static final String USER_JSON = """
            {"id":"3f2b1c0e-7a4d-4a52-9d57-1f3c2b6a9e10","name":"Ana","email":"ana@logitrack.com",
             "role":"CLIENTE","active":true,"createdAt":"2026-01-01T10:00:00Z"}""";

    private MockRestServiceServer server;
    private UserServiceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new UserServiceClient(builder, new UserServiceProperties("http://user-service", "internal-key"));
    }

    @Test
    void authenticateSendsCredentialsWithTheInternalKey() {
        server.expect(requestTo("http://user-service/internal/users/authenticate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Key", "internal-key"))
                .andExpect(content().json("{\"email\":\"ana@logitrack.com\",\"password\":\"secret123\"}"))
                .andRespond(withSuccess(USER_JSON, MediaType.APPLICATION_JSON));

        Optional<UserInfo> user = client.authenticate("ana@logitrack.com", "secret123");

        assertThat(user).hasValueSatisfying(found -> {
            assertThat(found.id()).isEqualTo(USER_ID);
            assertThat(found.role()).isEqualTo("CLIENTE");
        });
        server.verify();
    }

    @Test
    void authenticateReturnsEmptyWhenCredentialsAreRejected() {
        server.expect(requestTo("http://user-service/internal/users/authenticate"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(client.authenticate("ana@logitrack.com", "wrong")).isEmpty();
    }

    @Test
    void authenticateTreatsServerErrorsAsUnavailability() {
        server.expect(requestTo("http://user-service/internal/users/authenticate")).andRespond(withServerError());

        assertThatThrownBy(() -> client.authenticate("ana@logitrack.com", "secret123"))
                .isInstanceOf(UserServiceUnavailableException.class);
    }

    @Test
    void authenticateTreatsAnInvalidInternalKeyAsAMisconfigurationNotAsBadCredentials() {
        server.expect(requestTo("http://user-service/internal/users/authenticate"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.authenticate("ana@logitrack.com", "secret123"))
                .isInstanceOf(UserServiceUnavailableException.class);
    }

    @Test
    void findActiveByIdReturnsTheUser() {
        server.expect(requestTo("http://user-service/internal/users/" + USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(USER_JSON, MediaType.APPLICATION_JSON));

        assertThat(client.findActiveById(USER_ID)).hasValueSatisfying(found -> assertThat(found.name()).isEqualTo("Ana"));
    }

    @Test
    void findActiveByIdReturnsEmptyWhenTheUserIsMissing() {
        server.expect(requestTo("http://user-service/internal/users/" + USER_ID)).andRespond(withResourceNotFound());

        assertThat(client.findActiveById(USER_ID)).isEmpty();
    }
}
