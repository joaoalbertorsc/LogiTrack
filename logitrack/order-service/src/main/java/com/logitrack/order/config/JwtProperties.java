package com.logitrack.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "logitrack.jwt")
public record JwtProperties(String secret, String issuer) {
}
