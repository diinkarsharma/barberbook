-- Removes ALL load-test data (shops "Load Shop 01..10", their barbers, shifts, services, bookings, and the
-- load-owner / load-barber / load-customer accounts). Demo data is not touched.
-- Re-create it any time with load/run.sh.
--   docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < load/cleanup.sql
\set ON_ERROR_STOP on
BEGIN;
CREATE TEMP TABLE load_users ON COMMIT DROP AS
    SELECT id FROM users WHERE email LIKE 'load-%@load.local';
CREATE TEMP TABLE load_shops ON COMMIT DROP AS
    SELECT id FROM shops WHERE name LIKE 'Load Shop %';

DELETE FROM idempotency_keys WHERE user_id IN (SELECT id FROM load_users);
DELETE FROM waitlist_entries WHERE customer_id IN (SELECT id FROM load_users);
DELETE FROM walkin_queue     WHERE shop_id IN (SELECT id FROM load_shops);
DELETE FROM bookings         WHERE barber_id IN (SELECT id FROM barbers WHERE shop_id IN (SELECT id FROM load_shops))
                                OR customer_id IN (SELECT id FROM load_users);
DELETE FROM barber_shifts    WHERE barber_id IN (SELECT id FROM barbers WHERE shop_id IN (SELECT id FROM load_shops));
DELETE FROM barber_breaks    WHERE barber_id IN (SELECT id FROM barbers WHERE shop_id IN (SELECT id FROM load_shops));
DELETE FROM barber_time_off  WHERE barber_id IN (SELECT id FROM barbers WHERE shop_id IN (SELECT id FROM load_shops));
DELETE FROM barbers          WHERE shop_id IN (SELECT id FROM load_shops);
DELETE FROM services         WHERE shop_id IN (SELECT id FROM load_shops);
DELETE FROM shops            WHERE id IN (SELECT id FROM load_shops);
DELETE FROM users            WHERE id IN (SELECT id FROM load_users);
COMMIT;
\echo 'Load data removed.'
