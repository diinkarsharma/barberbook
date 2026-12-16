package com.barberbook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The generated API description lists our endpoints, the JWT scheme and the idempotency header. */
@IntegrationTest
class OpenApiTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void apiDocsArePublicAndDescribeTheApi() {
        MvcTestResult docs = mvc.get().uri("/v3/api-docs").exchange();

        assertThat(docs).hasStatusOk();
        assertThat(docs).bodyJson().extractingPath("$.info.title").isEqualTo("BarberBook API");
        assertThat(docs).bodyJson().extractingPath("$.components.securitySchemes.bearerAuth.scheme").isEqualTo("bearer");
        assertThat(docs).bodyJson().extractingPath("$.paths").asMap().containsKeys(
                "/api/v1/auth/login", "/api/v1/holds", "/api/v1/bookings/{bookingId}/confirm",
                "/api/v1/barbers/{barberId}/slots", "/api/v1/waitlist", "/api/v1/shops/{shopId}/queue");
        assertThat(docs).bodyJson()
                .extractingPath("$.paths['/api/v1/bookings/{bookingId}/confirm'].post.parameters[*].name")
                .asArray().contains("Idempotency-Key");
    }

    @Test
    void swaggerUiIsServed() {
        assertThat(mvc.get().uri("/swagger-ui/index.html")).hasStatusOk();
    }
}
