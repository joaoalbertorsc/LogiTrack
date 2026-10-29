package com.logitrack.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "logitrack.internal")
public record InternalApiProperties(String apiKey) {
}
