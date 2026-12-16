package com.barberbook.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Describes the API for springdoc. The document is generated from the controllers at runtime:
 *   /v3/api-docs        machine-readable OpenAPI 3 JSON
 *   /swagger-ui.html    clickable docs; press "Authorize" and paste an access token from /api/v1/auth/login
 */
@Configuration(proxyBeanMethods = false)
@OpenAPIDefinition(
        info = @Info(
                title = "BarberBook API",
                version = "v1",
                description = """
                        Booking platform for barbershops.
                        Errors use RFC 9457 problem details with a stable "code" field.
                        POST /holds and POST /bookings/{id}/confirm need an Idempotency-Key header (e.g. a UUID).
                        Live updates: STOMP over WebSocket at /ws (JWT in the CONNECT frame)."""),
        security = @SecurityRequirement(name = OpenApiConfig.BEARER))
@SecurityScheme(name = OpenApiConfig.BEARER, type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class OpenApiConfig {

    public static final String BEARER = "bearerAuth";
}
