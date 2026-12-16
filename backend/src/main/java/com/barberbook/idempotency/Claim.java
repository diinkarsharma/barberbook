package com.barberbook.idempotency;

/**
 * Result of trying to claim an idempotency key. A sealed interface lists every possible outcome,
 * so a switch over it must handle all four (the compiler checks).
 */
public sealed interface Claim {

    /** The key was new: this request owns it and must do the work. */
    record Acquired() implements Claim {
    }

    /** The key was used before for a DIFFERENT request (method, path or body differ). */
    record Mismatch() implements Claim {
    }

    /** The first request with this key is still running. */
    record InProgress() implements Claim {
    }

    /** The first request finished; here is its response. */
    record Replay(StoredResponse response) implements Claim {
    }
}
