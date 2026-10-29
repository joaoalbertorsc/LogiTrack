package com.logitrack.user.config;

import com.logitrack.user.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Makes sure a fresh environment always has an administrator able to create other accounts.
 */
@Component
@EnableConfigurationProperties(BootstrapAdminProperties.class)
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final UserService userService;
    private final BootstrapAdminProperties properties;

    public AdminBootstrapRunner(UserService userService, BootstrapAdminProperties properties) {
        this.userService = userService;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (properties.email() == null || properties.email().isBlank()) {
            log.info("Bootstrap admin disabled (no email configured)");
            return;
        }
        if (userService.ensureAdminExists(properties.name(), properties.email(), properties.password())) {
            log.info("Bootstrap administrator created: {}", properties.email());
        }
    }
}
