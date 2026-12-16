-- Hands-on demo of the no_overlap exclusion constraint.
-- Everything runs inside one transaction and is rolled back, so the database is left unchanged.
-- Run from the repo root:
--   docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < backend/src/test/resources/sql/overlap-demo.sql

\set ON_ERROR_STOP off
BEGIN;

INSERT INTO users (email, password_hash, name, role) VALUES
    ('demo-owner@x.local',  'x', 'Owner',  'OWNER'),
    ('demo-cust@x.local',   'x', 'Ravi',   'CUSTOMER'),
    ('demo-barber@x.local', 'x', 'Arjun',  'BARBER');
INSERT INTO shops (owner_id, name)
    SELECT id, 'Demo Shop' FROM users WHERE email = 'demo-owner@x.local';
INSERT INTO barbers (shop_id, user_id, display_name)
    SELECT s.id, u.id, 'Arjun' FROM shops s, users u
    WHERE s.name = 'Demo Shop' AND u.email = 'demo-barber@x.local';
INSERT INTO services (shop_id, name, duration_minutes, price_display)
    SELECT id, 'Haircut', 30, 'Rs 300' FROM shops WHERE name = 'Demo Shop';

\echo '--- 1) Book Arjun 10:00-10:30 (should work)'
INSERT INTO bookings (barber_id, customer_id, service_id, start_at, end_at, status)
    SELECT b.id, u.id, s.id, '2030-01-15 10:00+05:30', '2030-01-15 10:30+05:30', 'CONFIRMED'
    FROM barbers b, users u, services s
    WHERE b.display_name = 'Arjun' AND u.email = 'demo-cust@x.local' AND s.name = 'Haircut';

\echo '--- 2) Book Arjun 10:30-11:00, touching the first one (should work)'
INSERT INTO bookings (barber_id, customer_id, service_id, start_at, end_at, status)
    SELECT b.id, u.id, s.id, '2030-01-15 10:30+05:30', '2030-01-15 11:00+05:30', 'CONFIRMED'
    FROM barbers b, users u, services s
    WHERE b.display_name = 'Arjun' AND u.email = 'demo-cust@x.local' AND s.name = 'Haircut';

\echo '--- What the generated slot column looks like:'
SELECT id, slot, status FROM bookings ORDER BY start_at;

SAVEPOINT before_overlap;
\echo '--- 3) Book Arjun 10:15-10:45, overlapping both (should FAIL with no_overlap)'
INSERT INTO bookings (barber_id, customer_id, service_id, start_at, end_at, status, hold_expires_at)
    SELECT b.id, u.id, s.id, '2030-01-15 10:15+05:30', '2030-01-15 10:45+05:30', 'HELD', now()
    FROM barbers b, users u, services s
    WHERE b.display_name = 'Arjun' AND u.email = 'demo-cust@x.local' AND s.name = 'Haircut';
ROLLBACK TO SAVEPOINT before_overlap;

\echo '--- The && operator directly: do these ranges overlap?'
SELECT tstzrange('2030-01-15 10:00+05:30', '2030-01-15 10:30+05:30', '[)')
    && tstzrange('2030-01-15 10:15+05:30', '2030-01-15 10:45+05:30', '[)') AS overlap_10_15,
       tstzrange('2030-01-15 10:00+05:30', '2030-01-15 10:30+05:30', '[)')
    && tstzrange('2030-01-15 10:30+05:30', '2030-01-15 11:00+05:30', '[)') AS touching_10_30;

ROLLBACK;
\echo '--- Rolled back: database unchanged.'
