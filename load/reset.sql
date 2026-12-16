-- Before each run: remove bookings and idempotency keys made by load customers in earlier runs,
-- so every run starts from the same empty calendar. Demo data is not touched.
\set ON_ERROR_STOP on
BEGIN;
DELETE FROM idempotency_keys
WHERE user_id IN (SELECT id FROM users WHERE email LIKE 'load-customer-%@load.local');
DELETE FROM bookings
WHERE customer_id IN (SELECT id FROM users WHERE email LIKE 'load-customer-%@load.local');
COMMIT;
\echo 'Load bookings reset.'
