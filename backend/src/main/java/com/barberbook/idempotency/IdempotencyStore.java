package com.barberbook.idempotency;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The "receipt notebook": the idempotency_keys table, primary key (user_id, key).
 * Every method runs outside any app transaction, so each statement commits on its own and other requests
 * see it immediately. That matters: a claim must be visible to a parallel request at once.
 */
public class IdempotencyStore {

    private static final int CLAIM_ATTEMPTS = 3;

    private final JdbcTemplate jdbc;
    private final Duration retention;
    private final Duration inProgressTimeout;

    public IdempotencyStore(JdbcTemplate jdbc, Duration retention, Duration inProgressTimeout) {
        this.jdbc = jdbc;
        this.retention = retention;
        this.inProgressTimeout = inProgressTimeout;
    }

    /**
     * Two requests with the same key both run the INSERT; the primary key lets exactly one row in.
     * "ON CONFLICT DO NOTHING" means the loser gets "0 rows inserted" instead of an error, then reads the row.
     * The loop covers a rare gap: the winner may release its row between our INSERT and our SELECT.
     */
    public Claim claim(long userId, String key, String requestHash, Instant now) {
        for (int attempt = 0; attempt < CLAIM_ATTEMPTS; attempt++) {
            // Forget keys past their 24-hour life, and "in progress" entries left behind by a crash.
            jdbc.update("""
                    DELETE FROM idempotency_keys
                    WHERE user_id = ? AND key = ?
                      AND (created_at < ? OR (response_status IS NULL AND created_at < ?))
                    """, userId, key, ts(now.minus(retention)), ts(now.minus(inProgressTimeout)));

            int inserted = jdbc.update("""
                    INSERT INTO idempotency_keys (user_id, key, request_hash, created_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (user_id, key) DO NOTHING
                    """, userId, key, requestHash, ts(now));
            if (inserted == 1) {
                return new Claim.Acquired();
            }

            List<Claim> existing = jdbc.query("""
                    SELECT request_hash, response_status, response_content_type, response_location, response_body
                    FROM idempotency_keys WHERE user_id = ? AND key = ?
                    """, (rs, row) -> {
                if (!rs.getString("request_hash").equals(requestHash)) {
                    return new Claim.Mismatch();
                }
                int status = rs.getInt("response_status");
                if (rs.wasNull()) {
                    return new Claim.InProgress();
                }
                return new Claim.Replay(new StoredResponse(status, rs.getString("response_content_type"),
                        rs.getString("response_location"), rs.getString("response_body")));
            }, userId, key);
            if (!existing.isEmpty()) {
                return existing.getFirst();
            }
        }
        return new Claim.InProgress();
    }

    /** Saves the finished response under the key. Later requests with the same key get it back. */
    public void complete(long userId, String key, StoredResponse response) {
        jdbc.update("""
                UPDATE idempotency_keys
                SET response_status = ?, response_content_type = ?, response_location = ?, response_body = ?
                WHERE user_id = ? AND key = ?
                """, response.status(), response.contentType(), response.location(), response.body(), userId, key);
    }

    /** Gives the key back (server error, retryable conflict): the client may retry with the same key. */
    public void release(long userId, String key) {
        jdbc.update("DELETE FROM idempotency_keys WHERE user_id = ? AND key = ? AND response_status IS NULL",
                userId, key);
    }

    /** Removes everything past the retention period. Returns how many rows were deleted. */
    public int deleteExpired(Instant now) {
        return jdbc.update("DELETE FROM idempotency_keys WHERE created_at < ?", ts(now.minus(retention)));
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }
}
