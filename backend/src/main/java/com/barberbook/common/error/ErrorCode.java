package com.barberbook.common.error;

/**
 * Stable, machine-readable error codes. Clients (the React app, k6, tests) switch on these,
 * never on the human-readable "detail" text, which may change.
 * Errors produced by Spring itself (404 unknown URL, 405 wrong method, ...) use the HTTP status name instead.
 */
public enum ErrorCode {
    VALIDATION_FAILED,
    MALFORMED_REQUEST,
    NOT_FOUND,
    SLOT_TAKEN,
    BOOKING_STATE_CONFLICT,
    CONCURRENT_UPDATE,
    DATA_CONFLICT,
    UNAUTHORIZED,
    FORBIDDEN,
    INVALID_CREDENTIALS,
    EMAIL_TAKEN,
    SCHEDULE_OVERLAP,
    SLOT_UNAVAILABLE,
    HOLD_LIMIT_REACHED,
    HOLD_EXPIRED,
    ALREADY_ON_WAITLIST,
    WAITLIST_OFFER_PENDING,
    ALREADY_IN_QUEUE,
    BARBER_BUSY,
    QUEUE_STATE_CONFLICT,
    IDEMPOTENCY_KEY_REQUIRED,
    IDEMPOTENCY_KEY_REUSED,
    REQUEST_IN_PROGRESS,
    PAYLOAD_TOO_LARGE,
    INTERNAL_ERROR
}
