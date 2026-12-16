package com.barberbook.idempotency;

/** A response saved under an idempotency key, replayed byte for byte on retries. */
public record StoredResponse(int status, String contentType, String location, String body) {
}
