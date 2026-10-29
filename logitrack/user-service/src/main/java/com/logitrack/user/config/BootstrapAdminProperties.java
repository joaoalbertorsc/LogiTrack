package com.logitrack.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "logitrack.bootstrap-admin")
public record BootstrapAdminProperties(String name, String email, String password) {
}
