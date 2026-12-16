package com.barberbook.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** The two pure decisions inside the filter, tested on their own. */
class IdempotencyFilterUnitTest {

    @Test
    void successAndFinalClientErrorsAreStoredButServerErrorsAndRetryableConflictsAreNot() {
        assertThat(IdempotencyFilter.shouldStore(201, "{}")).isTrue();
        assertThat(IdempotencyFilter.shouldStore(409, "{\"code\":\"SLOT_TAKEN\"}")).isTrue();
        assertThat(IdempotencyFilter.shouldStore(404, "{\"code\":\"NOT_FOUND\"}")).isTrue();

        assertThat(IdempotencyFilter.shouldStore(409, "{\"code\":\"CONCURRENT_UPDATE\"}")).isFalse();
        assertThat(IdempotencyFilter.shouldStore(500, "{\"code\":\"INTERNAL_ERROR\"}")).isFalse();
        assertThat(IdempotencyFilter.shouldStore(503, "")).isFalse();
    }

    @Test
    void hashDependsOnMethodPathAndBody() {
        byte[] body = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);
        String base = IdempotencyFilter.hash("POST", "/api/v1/holds", body);

        assertThat(IdempotencyFilter.hash("POST", "/api/v1/holds", body)).isEqualTo(base);
        assertThat(IdempotencyFilter.hash("POST", "/api/v1/bookings/1/confirm", body)).isNotEqualTo(base);
        assertThat(IdempotencyFilter.hash("POST", "/api/v1/holds", "{\"a\":2}".getBytes(StandardCharsets.UTF_8)))
                .isNotEqualTo(base);
        assertThat(base).hasSize(64);   // SHA-256 = 32 bytes = 64 hex characters
    }
}
