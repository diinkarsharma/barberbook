-- Load-test data, separate from the demo data: 10 shops x 5 barbers, 200 customers.
-- Every barber works 09:00-21:00 every day. One 30-minute Haircut per shop.
-- All load accounts share one password, passed in by load/run.sh as the psql variable "pw" (never stored here).
-- Safe to run twice: it does nothing if the load shops already exist.

\set ON_ERROR_STOP on
BEGIN;

SELECT EXISTS (SELECT 1 FROM shops WHERE name = 'Load Shop 01') AS already_seeded \gset
\if :already_seeded
  \echo 'Load data already present, nothing to do.'
\else
  -- pgcrypto's crypt() makes a real BCrypt hash ($2a$, cost 10) that Spring's BCrypt accepts.
  -- One hash for every load account is fine: they're throwaway test accounts with the same password.
  CREATE EXTENSION IF NOT EXISTS pgcrypto;
  SELECT '{bcrypt}' || crypt(:'pw', gen_salt('bf', 10)) AS pw_hash \gset
  DROP EXTENSION pgcrypto;

  INSERT INTO users (email, password_hash, name, role)
  SELECT format('load-owner-%s@load.local', lpad(s::text, 2, '0')), :'pw_hash', format('Load Owner %s', s), 'OWNER'
  FROM generate_series(1, 10) s;

  INSERT INTO shops (owner_id, name, timezone)
  SELECT u.id, format('Load Shop %s', lpad(s::text, 2, '0')), 'Asia/Kolkata'
  FROM generate_series(1, 10) s
  JOIN users u ON u.email = format('load-owner-%s@load.local', lpad(s::text, 2, '0'));

  INSERT INTO services (shop_id, name, duration_minutes, price_display)
  SELECT id, 'Haircut', 30, 'Rs 300' FROM shops WHERE name LIKE 'Load Shop %';

  INSERT INTO users (email, password_hash, name, role)
  SELECT format('load-barber-%s@load.local', lpad(b::text, 2, '0')), :'pw_hash', format('Load Barber %s', b), 'BARBER'
  FROM generate_series(1, 50) b;

  -- Barbers 1-5 in shop 01, 6-10 in shop 02, and so on.
  INSERT INTO barbers (shop_id, user_id, display_name)
  SELECT sh.id, u.id, format('Load Barber %s', b)
  FROM generate_series(1, 50) b
  JOIN users u ON u.email = format('load-barber-%s@load.local', lpad(b::text, 2, '0'))
  JOIN shops sh ON sh.name = format('Load Shop %s', lpad(((b - 1) / 5 + 1)::text, 2, '0'));

  INSERT INTO barber_shifts (barber_id, day_of_week, start_time, end_time)
  SELECT br.id, d, '09:00', '21:00'
  FROM barbers br JOIN shops sh ON sh.id = br.shop_id AND sh.name LIKE 'Load Shop %'
  CROSS JOIN generate_series(1, 7) d;

  INSERT INTO users (email, password_hash, name, role)
  SELECT format('load-customer-%s@load.local', lpad(c::text, 3, '0')), :'pw_hash', format('Load Customer %s', c), 'CUSTOMER'
  FROM generate_series(1, 200) c;

  \echo 'Load data created: 10 shops, 50 barbers, 200 customers.'
\endif

COMMIT;
