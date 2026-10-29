package com.logitrack.auth.client;

import java.util.Optional;
import java.util.UUID;

import com.logitrack.auth.config.UserServiceProperties;
import com.logitrack.auth.dto.UserInfo;
import com.logitrack.auth.exception.UserServiceUnavailableException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Calls the internal API of the user-service, which owns user data and password hashes.
 * Requests are authenticated with a shared API key and are never exposed to end users.
 */
@Component
public class UserServiceClient {

    static final String INTERNAL_KEY_HEADER = "X-Internal-Key";

    private final RestClient restClient;

    public UserServiceClient(RestClient.Builder builder, UserServiceProperties properties) {
        this.restClient = builder
                .baseUrl(properties.baseUrl())
                .defaultHeader(INTERNAL_KEY_HEADER, properties.apiKey())
                .build();
    }

    /**
     * @return the user when the credentials are valid and the account is active, empty otherwise
     */
    public Optional<UserInfo> authenticate(String email, String password) {
        try {
            UserInfo user = restClient.post()
                    .uri("/internal/users/authenticate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new Credentials(email, password))
                    .retrieve()
                    .body(UserInfo.class);
            return Optional.ofNullable(user);
        } catch (HttpClientErrorException.Unauthorized ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw new UserServiceUnavailableException("Could not authenticate against user-service", ex);
        }
    }

    /**
     * @return the active user with the given id, empty when it does not exist or was deactivated
     */
    public Optional<UserInfo> findActiveById(UUID id) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/internal/users/{id}", id)
                    .retrieve()
                    .body(UserInfo.class));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw new UserServiceUnavailableException("Could not load user from user-service", ex);
        }
    }

    private record Credentials(String email, String password) {
    }
}
