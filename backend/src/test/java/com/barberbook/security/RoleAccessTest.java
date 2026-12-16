package com.barberbook.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.common.error.GlobalExceptionHandler;
import com.barberbook.config.BarberBookProperties;
import com.barberbook.config.TimeConfig;
import com.barberbook.user.Role;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The real SecurityConfig and JWT setup on a test-only controller, without a database.
 * Covers both directions: allowed callers get in; missing, forged, expired and wrong-role callers don't.
 */
@WebMvcTest(controllers = RoleAccessTest.RoleTestController.class)
@Import({RoleAccessTest.RoleTestController.class, SecurityConfig.class, JwtConfig.class, TokenService.class,
        TimeConfig.class, ProblemAuthenticationEntryPoint.class, ProblemAccessDeniedHandler.class,
        ProblemResponseWriter.class, GlobalExceptionHandler.class})
// Web slices skip @ConfigurationPropertiesScan, so register our settings record explicitly.
@EnableConfigurationProperties(BarberBookProperties.class)
class RoleAccessTest {

    @Autowired MockMvcTester mvc;
    @Autowired TokenService tokenService;
    @Autowired JwtEncoder realEncoder;

    // ----- authentication: who are you? -----

    @Test
    void noTokenIs401WithBearerChallengeAndProblemBody() {
        MvcTestResult result = mvc.get().uri("/test/roles/any").exchange();

        assertProblem(result, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
        assertThat(result).headers().containsHeader(HttpHeaders.WWW_AUTHENTICATE);
        assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    @Test
    void garbageTokenIs401() {
        assertProblem(call("/test/roles/any", "not-a-jwt"), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
    }

    @Test
    void tokenSignedWithAnotherKeyIs401() {
        byte[] otherKey = "a-completely-different-32-byte-key!!".getBytes(StandardCharsets.UTF_8);
        JwtEncoder attackerEncoder = new NimbusJwtEncoder(
                new ImmutableSecret<SecurityContext>(new SecretKeySpec(otherKey, "HmacSHA256")));
        String forged = encode(attackerEncoder, validClaims(Role.OWNER).build());

        assertProblem(call("/test/roles/staff", forged), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
    }

    @Test
    void unsignedAlgNoneTokenIs401() {
        String header = base64Url("{\"alg\":\"none\"}");
        String payload = base64Url("{\"iss\":\"barberbook\",\"sub\":\"1\",\"roles\":[\"OWNER\"],\"exp\":4102444800}");
        String unsigned = header + "." + payload + ".";

        assertProblem(call("/test/roles/staff", unsigned), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
    }

    @Test
    void expiredTokenIs401() {
        Instant twoHoursAgo = Instant.now().minus(Duration.ofHours(2));
        String expired = encode(realEncoder, validClaims(Role.CUSTOMER)
                .issuedAt(twoHoursAgo)
                .expiresAt(twoHoursAgo.plus(Duration.ofHours(1)))
                .build());

        assertProblem(call("/test/roles/any", expired), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
    }

    @Test
    void tokenFromAnotherIssuerIs401() {
        String foreign = encode(realEncoder, validClaims(Role.CUSTOMER).issuer("someone-else").build());

        assertProblem(call("/test/roles/any", foreign), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
    }

    @Test
    void validTokenIsAccepted() {
        assertThat(call("/test/roles/any", token(Role.CUSTOMER)))
                .hasStatusOk().hasBodyTextEqualTo("hello user 42");
    }

    // ----- authorization: what may you do? -----

    @Test
    void customerCanCallCustomerEndpoint() {
        assertThat(call("/test/roles/customer", token(Role.CUSTOMER))).hasStatusOk();
    }

    @Test
    void customerCannotCallStaffEndpoint() {
        assertProblem(call("/test/roles/staff", token(Role.CUSTOMER)), HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    @Test
    void barberAndOwnerCanCallStaffEndpoint() {
        assertThat(call("/test/roles/staff", token(Role.BARBER))).hasStatusOk();
        assertThat(call("/test/roles/staff", token(Role.OWNER))).hasStatusOk();
    }

    @Test
    void barberCannotCallCustomerEndpoint() {
        assertProblem(call("/test/roles/customer", token(Role.BARBER)), HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    // ----- helpers -----

    private MvcTestResult call(String uri, String token) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private String token(Role role) {
        return tokenService.issue(42L, role, "Test User").value();
    }

    private static JwtClaimsSet.Builder validClaims(Role role) {
        Instant now = Clock.systemUTC().instant();
        return JwtClaimsSet.builder()
                .issuer("barberbook")
                .subject("42")
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofHours(1)))
                .claim(TokenService.ROLES_CLAIM, List.of(role.name()));
    }

    private static String encode(JwtEncoder encoder, JwtClaimsSet claims) {
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private static String base64Url(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertProblem(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value());
    }

    @RestController
    @RequestMapping("/test/roles")
    static class RoleTestController {

        @GetMapping("/any")
        String any(@org.springframework.security.core.annotation.AuthenticationPrincipal
                   org.springframework.security.oauth2.jwt.Jwt jwt) {
            return "hello user " + CurrentUser.from(jwt).id();
        }

        @GetMapping("/customer")
        @PreAuthorize("hasRole('CUSTOMER')")
        String customer() {
            return "customer area";
        }

        @GetMapping("/staff")
        @PreAuthorize("hasAnyRole('BARBER', 'OWNER')")
        String staff() {
            return "staff area";
        }
    }
}
