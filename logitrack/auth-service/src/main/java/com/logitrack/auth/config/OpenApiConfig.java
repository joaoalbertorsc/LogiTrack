package com.logitrack.auth.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI authOpenApi() {
        return new OpenAPI().info(new Info()
                .title("LogiTrack Auth Service API")
                .version("1.0.0")
                .description("Authenticates users against the user-service and issues signed JWT access tokens "
                        + "plus rotating refresh tokens. All endpoints are public."));
    }
}
