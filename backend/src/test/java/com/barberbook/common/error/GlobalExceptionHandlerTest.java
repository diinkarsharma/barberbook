package com.barberbook.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.booking.InvalidBookingStateException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Web-layer slice test: starts only Spring MVC (no database, no Redis), so it runs in about a second.
 * The controller below throws every kind of error on purpose. It is nested in this test class, so
 * Spring Boot never picks it up anywhere else; this test adds it explicitly with @Import.
 */
@WebMvcTest(controllers = GlobalExceptionHandlerTest.ErrorTestController.class)
@AutoConfigureMockMvc(addFilters = false) // this test is about error format; security has its own tests
@Import({GlobalExceptionHandlerTest.ErrorTestController.class, GlobalExceptionHandler.class})
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void validationErrorsListEveryBadField() {
        MvcTestResult result = mvc.post().uri("/test/errors/echo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "", "email": "not-an-email", "minutes": 0}
                        """)
                .exchange();

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Request validation failed.");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field")
                .asArray().containsExactly("email", "minutes", "name");
        assertThat(result).bodyJson().extractingPath("$.errors[1].message")
                .isEqualTo("must be greater than or equal to 1");
    }

    @Test
    void validRequestPasses() {
        assertThat(mvc.post().uri("/test/errors/echo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Ravi", "email": "ravi@example.com", "minutes": 30}
                        """))
                .hasStatusOk()
                .bodyJson().extractingPath("$.name").isEqualTo("Ravi");
    }

    @Test
    void requestParamValidationUsesSameFormat() {
        MvcTestResult result = mvc.get().uri("/test/errors/count?count=0").exchange();

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("count");
    }

    @Test
    void bodyFieldErrorsKeepTheirFieldNamesWhenTheMethodAlsoHasAConstrainedHeader() {
        MvcTestResult result = mvc.post().uri("/test/errors/header-and-body")
                .header("X-Key", "abc")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "", "email": "ravi@example.com", "minutes": 30}
                        """)
                .exchange();

        assertProblem(result, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactly("name");
    }

    @Test
    void malformedJsonIsReportedWithoutParserDetails() {
        MvcTestResult result = mvc.post().uri("/test/errors/echo")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ this is not json")
                .exchange();

        assertProblem(result, HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST");
    }

    @Test
    void notFoundException() {
        MvcTestResult result = mvc.get().uri("/test/errors/not-found").exchange();

        assertProblem(result, HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Booking 42 not found");
        assertThat(result).bodyJson().extractingPath("$.instance").isEqualTo("/test/errors/not-found");
    }

    @Test
    void unknownUrlUsesSameFormat() {
        assertProblem(mvc.get().uri("/no/such/path").exchange(), HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void wrongHttpMethodUsesSameFormat() {
        assertProblem(mvc.delete().uri("/test/errors/not-found").exchange(),
                HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED");
    }

    @Test
    void exclusionViolationBecomesSlotTaken() {
        MvcTestResult result = mvc.get().uri("/test/errors/slot-taken").exchange();

        assertProblem(result, HttpStatus.CONFLICT, "SLOT_TAKEN");
        assertThat(result).bodyJson().extractingPath("$.detail")
                .isEqualTo("That time slot is no longer available.");
    }

    @Test
    void otherIntegrityViolationsDoNotLeakConstraintNames() {
        MvcTestResult result = mvc.get().uri("/test/errors/other-integrity").exchange();

        assertProblem(result, HttpStatus.CONFLICT, "DATA_CONFLICT");
        assertThat(result).bodyText().doesNotContain("users_email_uq");
    }

    @Test
    void invalidBookingStateIsConflict() {
        assertProblem(mvc.get().uri("/test/errors/booking-state").exchange(),
                HttpStatus.CONFLICT, "BOOKING_STATE_CONFLICT");
    }

    @Test
    void optimisticLockFailureIsConflict() {
        assertProblem(mvc.get().uri("/test/errors/optimistic").exchange(),
                HttpStatus.CONFLICT, "CONCURRENT_UPDATE");
    }

    @Test
    void deadlockVictimIsRetryableConflictNot500() {
        assertProblem(mvc.get().uri("/test/errors/deadlock").exchange(), HttpStatus.CONFLICT, "CONCURRENT_UPDATE");
    }

    @Test
    void unexpectedErrorsRevealNothingInternal() {
        MvcTestResult result = mvc.get().uri("/test/errors/boom").exchange();

        assertProblem(result, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
        assertThat(result).bodyText()
                .doesNotContain("hunter2")
                .doesNotContain("IllegalStateException")
                .doesNotContain("at com.barberbook");
    }

    /** Every error, whatever caused it, has the same content type and the same fields. */
    private static void assertProblem(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(status.value());
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo(status.getReasonPhrase());
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    @RestController
    @RequestMapping("/test/errors")
    static class ErrorTestController {

        record EchoRequest(
                @NotBlank String name,
                @NotNull @Email String email,
                @Min(1) @Max(480) int minutes) {
        }

        @PostMapping("/echo")
        EchoRequest echo(@Valid @RequestBody EchoRequest request) {
            return request;
        }

        @GetMapping("/count")
        int count(@RequestParam @Min(1) int count) {
            return count;
        }

        /** A constrained header AND a @Valid body: Spring switches to whole-method validation. */
        @PostMapping("/header-and-body")
        EchoRequest headerAndBody(@org.springframework.web.bind.annotation.RequestHeader("X-Key")
                                  @NotBlank String key,
                                  @Valid @RequestBody EchoRequest request) {
            return request;
        }

        @GetMapping("/not-found")
        void notFound() {
            throw new NotFoundException("Booking", 42);
        }

        @GetMapping("/slot-taken")
        void slotTaken() {
            throw new DataIntegrityViolationException("insert failed",
                    new SQLException("conflicting key value violates exclusion constraint \"no_overlap\"",
                            SqlStates.EXCLUSION_VIOLATION));
        }

        @GetMapping("/other-integrity")
        void otherIntegrity() {
            throw new DataIntegrityViolationException("insert failed",
                    new SQLException("duplicate key value violates unique constraint \"users_email_uq\"",
                            SqlStates.UNIQUE_VIOLATION));
        }

        @GetMapping("/booking-state")
        void bookingState() {
            throw new InvalidBookingStateException("Cannot cancel booking 7 in status HELD (needs CONFIRMED)");
        }

        @GetMapping("/optimistic")
        void optimistic() {
            throw new ObjectOptimisticLockingFailureException("com.barberbook.booking.Booking", 7L);
        }

        @GetMapping("/deadlock")
        void deadlock() {
            throw new org.springframework.dao.CannotAcquireLockException("deadlock",
                    new SQLException("ERROR: deadlock detected", "40P01"));
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("secret internal detail: password=hunter2");
        }
    }
}
