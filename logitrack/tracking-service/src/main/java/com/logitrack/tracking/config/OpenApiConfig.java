package com.logitrack.tracking.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    OpenAPI trackingOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("LogiTrack Tracking Service API")
                        .version("1.0.0")
                        .description("Read-only history of every order, built from the Kafka events published by "
                                + "the order and delivery services and stored in DynamoDB (LocalStack). "
                                + "Obtain a token from the auth-service and use the Authorize button."))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
