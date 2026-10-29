package com.logitrack.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection settings for the internal API exposed by the user-service.
 */
@ConfigurationProperties(prefix = "logitrack.user-service")
public record UserServiceProperties(String baseUrl, String apiKey) {
}
