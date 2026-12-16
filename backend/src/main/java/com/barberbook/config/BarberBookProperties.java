package com.barberbook.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed view of every "barberbook.*" key in application.yml.
 * Spring fills this record at startup and fails fast if a value is missing or invalid.
 */
@Validated
@ConfigurationProperties(prefix = "barberbook")
public record BarberBookProperties(
        @Valid @NotNull Holds holds,
        @Valid @NotNull Idempotency idempotency,
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Slots slots,
        @Valid @NotNull Web web) {

    public record Holds(
            @NotNull Duration ttl,
            @NotNull Duration waitlistOfferTtl,
            @Min(1) int maxActivePerCustomer,
            @NotNull Duration sweepInterval) {
    }

    /**
     * @param retention         how long a key and its saved response are kept (24 hours)
     * @param inProgressTimeout an "in progress" entry older than this is treated as abandoned (the app crashed
     *                          mid-request), so the client isn't stuck with 409 forever
     */
    public record Idempotency(
            @NotNull Duration retention,
            @NotNull Duration inProgressTimeout) {
    }

    /**
     * @param secret Base64 of at least 32 random bytes (256 bits), from the JWT_SECRET env var
     * @param issuer value of the "iss" claim; tokens from any other issuer are rejected
     * @param ttl    how long an access token is valid
     */
    public record Jwt(
            @NotBlank String secret,
            @NotBlank String issuer,
            @NotNull Duration ttl) {

        /** Never print the secret, even by accident in a log line. */
        @Override
        public String toString() {
            return "Jwt[secret=***, issuer=" + issuer + ", ttl=" + ttl + "]";
        }
    }

    /** @param step distance between offered start times, for example 15 minutes */
    public record Slots(
            @NotNull Duration step) {
    }

    /**
     * @param allowedOrigins web pages (scheme://host:port) allowed to open a WebSocket to this API,
     *                       for example the Vite dev server http://localhost:5173
     */
    public record Web(
            @NotEmpty List<String> allowedOrigins) {
    }
}
