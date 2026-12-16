package com.barberbook.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Register, login and "who am I" through the whole app, against real PostgreSQL. */
@IntegrationTest
class AuthIntegrationTest {

    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;

    /** Commits real rows, so clean before (in case) and after (for the next test). */
    @BeforeEach
    @AfterEach
    void cleanDatabase() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    @Test
    void registerCreatesCustomerAndReturnsWorkingToken() {
        MvcTestResult result = register("ravi@example.com", "correct-horse-battery", "Ravi");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
        assertThat(result).bodyJson().extractingPath("$.user.role").isEqualTo("CUSTOMER");
        assertThat(result).bodyJson().extractingPath("$.user.email").isEqualTo("ravi@example.com");
        assertThat(result).bodyText().doesNotContain("password").doesNotContain("bcrypt");

        assertThat(me(tokenOf(result))).hasStatusOk()
                .bodyJson().extractingPath("$.name").isEqualTo("Ravi");
    }

    @Test
    void passwordIsStoredAsBcryptHashNeverPlainText() {
        register("ravi@example.com", "correct-horse-battery", "Ravi");

        String stored = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = 'ravi@example.com'",
                String.class);
        assertThat(stored).startsWith("{bcrypt}$2").doesNotContain("correct-horse-battery");
    }

    @Test
    void callerCannotChooseTheirOwnRole() {
        MvcTestResult result = mvc.post().uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "sneaky@example.com", "password": "correct-horse-battery",
                         "name": "Sneaky", "role": "OWNER"}
                        """)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.user.role").isEqualTo("CUSTOMER");
    }

    @Test
    void duplicateEmailInAnyCaseIsRejected() {
        register("ravi@example.com", "correct-horse-battery", "Ravi");

        MvcTestResult second = register("RAVI@Example.com", "another-password-1", "Ravi 2");

        assertThat(second).hasStatus(HttpStatus.CONFLICT);
        assertThat(second).bodyJson().extractingPath("$.code").isEqualTo("EMAIL_TAKEN");
    }

    @Test
    void weakOrInvalidInputIsRejectedWithFieldErrors() {
        MvcTestResult result = register("not-an-email", "short", "");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field")
                .asArray().contains("email", "password", "name");
    }

    @Test
    void loginWithCorrectPasswordReturnsToken() {
        register("ravi@example.com", "correct-horse-battery", "Ravi");

        MvcTestResult result = login("Ravi@Example.com", "correct-horse-battery");

        assertThat(result).hasStatusOk();
        assertThat(me(tokenOf(result))).hasStatusOk();
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() {
        register("ravi@example.com", "correct-horse-battery", "Ravi");

        MvcTestResult wrongPassword = login("ravi@example.com", "wrong-password-123");
        MvcTestResult unknownEmail = login("nobody@example.com", "wrong-password-123");

        for (MvcTestResult result : new MvcTestResult[] {wrongPassword, unknownEmail}) {
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
            assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Email or password is incorrect.");
        }
    }

    @Test
    void protectedEndpointWithoutTokenIs401() {
        MvcTestResult result = mvc.get().uri("/api/v1/auth/me").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
    }

    @Test
    void healthStaysPublic() {
        assertThat(mvc.get().uri("/actuator/health")).hasStatusOk();
    }

    // ----- helpers -----

    private MvcTestResult register(String email, String password, String name) {
        return mvc.post().uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s", "name": "%s"}
                        """.formatted(email, password, name))
                .exchange();
    }

    private MvcTestResult login(String email, String password) {
        return mvc.post().uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password))
                .exchange();
    }

    private MvcTestResult me(String token) {
        return mvc.get().uri("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private static String tokenOf(MvcTestResult result) {
        String body = new String(result.getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.accessToken");
    }
}
