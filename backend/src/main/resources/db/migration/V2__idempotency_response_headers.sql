-- A replayed response must look exactly like the original, headers included:
-- 201 Created needs its Location header, and errors need application/problem+json.
ALTER TABLE idempotency_keys
    ADD COLUMN response_content_type TEXT,
    ADD COLUMN response_location     TEXT;
