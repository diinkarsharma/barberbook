package com.barberbook.common.error;

import java.util.Objects;
import org.springframework.http.HttpStatus;

/**
 * An error we expect and want to show the client: it carries its HTTP status, a stable code
 * and a message that is safe to send outside.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCode code;

    public ApiException(HttpStatus status, ErrorCode code, String message) {
        super(message);
        this.status = Objects.requireNonNull(status);
        this.code = Objects.requireNonNull(code);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public ErrorCode getCode() {
        return code;
    }
}
