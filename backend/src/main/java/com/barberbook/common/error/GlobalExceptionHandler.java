package com.barberbook.common.error;

import com.barberbook.booking.HoldExpiredException;
import com.barberbook.booking.InvalidBookingStateException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every exception into the same JSON shape (RFC 9457 "problem details"):
 * <pre>
 * { "type": "about:blank", "title": "Conflict", "status": 409,
 *   "detail": "That time slot is no longer available.", "instance": "/api/v1/holds",
 *   "code": "SLOT_TAKEN" }
 * </pre>
 * Validation errors add an "errors" list. Unexpected errors never reveal internal details.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ----- our own, expected errors -----

    @ExceptionHandler(ApiException.class)
    ProblemDetail handleApiException(ApiException ex) {
        return problem(ex.getStatus(), ex.getCode(), ex.getMessage());
    }

    /** More specific than InvalidBookingStateException, so Spring picks this one for expired holds. */
    @ExceptionHandler(HoldExpiredException.class)
    ProblemDetail handleHoldExpired(HoldExpiredException ex) {
        return problem(HttpStatus.CONFLICT, ErrorCode.HOLD_EXPIRED,
                "This hold has expired. Pick a slot and hold it again.");
    }

    @ExceptionHandler(InvalidBookingStateException.class)
    ProblemDetail handleInvalidBookingState(InvalidBookingStateException ex) {
        return problem(HttpStatus.CONFLICT, ErrorCode.BOOKING_STATE_CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ProblemDetail handleOptimisticLock(ObjectOptimisticLockingFailureException ex) {
        return problem(HttpStatus.CONFLICT, ErrorCode.CONCURRENT_UPDATE,
                "This record was changed by another request. Reload it and try again.");
    }

    /**
     * Deadlock victim (40P01) or lock wait failure. Nothing was written; the client may simply retry.
     * BookingLocks prevents the known deadlock, so this is a safety net, not a normal path.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ProblemDetail handleLockFailure(PessimisticLockingFailureException ex) {
        log.warn("Lock failure (SQLState {}), returning 409", SqlStates.of(ex));
        return problem(HttpStatus.CONFLICT, ErrorCode.CONCURRENT_UPDATE,
                "Another request changed this at the same moment. Please try again.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex) {
        if (SqlStates.EXCLUSION_VIOLATION.equals(SqlStates.of(ex))) {
            return problem(HttpStatus.CONFLICT, ErrorCode.SLOT_TAKEN, "That time slot is no longer available.");
        }
        log.warn("Data integrity violation (SQLState {})", SqlStates.of(ex), ex);
        return problem(HttpStatus.CONFLICT, ErrorCode.DATA_CONFLICT, "The request conflicts with existing data.");
    }

    /**
     * @PreAuthorize refusals are thrown inside the controller call, so they arrive here, not at the
     * security filter's handler. Without this method the catch-all below would turn them into a 500.
     */
    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN, "You are not allowed to do this.");
    }

    /** Last resort. Log everything for us; tell the client nothing internal. */
    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR, "An unexpected error occurred.");
    }

    // ----- Spring MVC's own errors, customised -----

    /** @Valid on a @RequestBody failed. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldViolation> errors = ex.getBindingResult().getAllErrors().stream()
                .map(error -> new FieldViolation(
                        error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName(),
                        error.getDefaultMessage()))
                .sorted(BY_FIELD_THEN_MESSAGE)
                .toList();
        return handleExceptionInternal(ex, validationProblem(errors), headers, status, request);
    }

    /**
     * Method-level validation failed. Spring uses this path when a controller method has constraints on plain
     * parameters (@RequestParam, @PathVariable, @RequestHeader). It then validates the whole method at once,
     * including any @Valid @RequestBody, and reports errors per PARAMETER. For a body we dig into its field
     * errors so the client still sees "serviceId", not the parameter name "request".
     */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldViolation> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> {
                    if (result instanceof ParameterErrors bodyErrors) {
                        return bodyErrors.getAllErrors().stream().map(error -> new FieldViolation(
                                error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName(),
                                error.getDefaultMessage()));
                    }
                    String name = result.getMethodParameter().getParameterName();
                    return result.getResolvableErrors().stream()
                            .map(error -> new FieldViolation(name, error.getDefaultMessage()));
                })
                .sorted(BY_FIELD_THEN_MESSAGE)
                .toList();
        return handleExceptionInternal(ex, validationProblem(errors), headers, HttpStatus.BAD_REQUEST, request);
    }

    /**
     * Every Spring MVC error passes through here: make sure each one carries a "code".
     * For many of Spring's own errors the body is still null when this method starts;
     * super builds it, so the code is added afterwards.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem && !hasCode(problem)) {
            problem.setProperty("code", ex instanceof HttpMessageNotReadableException
                    ? ErrorCode.MALFORMED_REQUEST.name()
                    : codeFromStatus(statusCode));
        }
        return response;
    }

    // ----- helpers -----

    private static final Comparator<FieldViolation> BY_FIELD_THEN_MESSAGE =
            Comparator.comparing(FieldViolation::field).thenComparing(FieldViolation::message);

    private static ProblemDetail problem(HttpStatus status, ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code.name());
        return problem;
    }

    private static ProblemDetail validationProblem(List<FieldViolation> errors) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                "Request validation failed.");
        problem.setProperty("errors", errors);
        return problem;
    }

    private static boolean hasCode(ProblemDetail problem) {
        Map<String, Object> properties = problem.getProperties();
        return properties != null && properties.containsKey("code");
    }

    private static String codeFromStatus(HttpStatusCode statusCode) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        return status != null ? status.name() : "HTTP_" + statusCode.value();
    }
}
