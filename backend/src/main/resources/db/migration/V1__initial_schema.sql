-- BarberBook initial schema.
-- All instants are timestamptz (stored as UTC). Shop-local maths happens in Java.

-- btree_gist lets a GiST index handle plain equality (barber_id WITH =),
-- so one exclusion constraint can combine "same barber" with "ranges overlap".
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- ---------------------------------------------------------------------------
-- People and shops
-- ---------------------------------------------------------------------------

CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email         TEXT        NOT NULL,
    password_hash TEXT        NOT NULL,
    name          TEXT        NOT NULL,
    role          TEXT        NOT NULL CHECK (role IN ('CUSTOMER', 'BARBER', 'OWNER')),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Case-insensitive uniqueness: Ravi@x.com and ravi@x.com are the same account.
CREATE UNIQUE INDEX users_email_uq ON users (lower(email));

CREATE TABLE shops (
    id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_id BIGINT NOT NULL REFERENCES users (id),
    name     TEXT   NOT NULL,
    timezone TEXT   NOT NULL DEFAULT 'Asia/Kolkata'
);

CREATE INDEX shops_owner_idx ON shops (owner_id);

CREATE TABLE barbers (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shop_id      BIGINT  NOT NULL REFERENCES shops (id),
    user_id      BIGINT  NOT NULL UNIQUE REFERENCES users (id),
    display_name TEXT    NOT NULL,
    active       BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX barbers_shop_idx ON barbers (shop_id);

CREATE TABLE services (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shop_id          BIGINT  NOT NULL REFERENCES shops (id),
    name             TEXT    NOT NULL,
    duration_minutes INTEGER NOT NULL CHECK (duration_minutes > 0 AND duration_minutes <= 480),
    price_display    TEXT    NOT NULL
);

CREATE INDEX services_shop_idx ON services (shop_id);

-- ---------------------------------------------------------------------------
-- Weekly schedule (shop-local wall-clock times) and time off (real instants)
-- day_of_week uses ISO numbering, same as java.time.DayOfWeek: 1 = Monday ... 7 = Sunday.
-- Shifts and breaks cannot cross midnight (documented limitation).
-- ---------------------------------------------------------------------------

CREATE TABLE barber_shifts (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    barber_id   BIGINT   NOT NULL REFERENCES barbers (id),
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_time  TIME     NOT NULL,
    end_time    TIME     NOT NULL,
    CHECK (start_time < end_time)
);

CREATE INDEX barber_shifts_barber_day_idx ON barber_shifts (barber_id, day_of_week);

CREATE TABLE barber_breaks (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    barber_id   BIGINT   NOT NULL REFERENCES barbers (id),
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_time  TIME     NOT NULL,
    end_time    TIME     NOT NULL,
    CHECK (start_time < end_time)
);

CREATE INDEX barber_breaks_barber_day_idx ON barber_breaks (barber_id, day_of_week);

CREATE TABLE barber_time_off (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    barber_id BIGINT      NOT NULL REFERENCES barbers (id),
    start_at  TIMESTAMPTZ NOT NULL,
    end_at    TIMESTAMPTZ NOT NULL,
    -- Postgres builds the range from the two columns; Java only reads/writes start_at and end_at.
    period    TSTZRANGE   GENERATED ALWAYS AS (tstzrange(start_at, end_at, '[)')) STORED,
    CHECK (start_at < end_at)
);

CREATE INDEX barber_time_off_period_idx ON barber_time_off USING gist (barber_id, period);

-- ---------------------------------------------------------------------------
-- Bookings: the table the no-double-booking guarantee lives on
-- ---------------------------------------------------------------------------

CREATE TABLE bookings (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    barber_id       BIGINT      NOT NULL REFERENCES barbers (id),
    customer_id     BIGINT      NOT NULL REFERENCES users (id),
    service_id      BIGINT      NOT NULL REFERENCES services (id),
    start_at        TIMESTAMPTZ NOT NULL,
    end_at          TIMESTAMPTZ NOT NULL,
    -- '[)' = start included, end excluded, so 10:00-10:30 and 10:30-11:00 do not overlap.
    slot            TSTZRANGE   GENERATED ALWAYS AS (tstzrange(start_at, end_at, '[)')) STORED,
    status          TEXT        NOT NULL
                    CHECK (status IN ('HELD', 'CONFIRMED', 'CANCELLED', 'EXPIRED', 'COMPLETED')),
    hold_expires_at TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    version         BIGINT      NOT NULL DEFAULT 0,
    CHECK (start_at < end_at),
    CHECK (status <> 'HELD' OR hold_expires_at IS NOT NULL)
);

-- The real guarantee: for the same barber, no two active bookings may overlap in time.
-- Only HELD and CONFIRMED rows take part; cancelled or expired rows free the time again.
ALTER TABLE bookings ADD CONSTRAINT no_overlap
    EXCLUDE USING gist (barber_id WITH =, slot WITH &&)
    WHERE (status IN ('HELD', 'CONFIRMED'));

-- "My bookings" and the per-customer hold cap.
CREATE INDEX bookings_customer_status_idx ON bookings (customer_id, status);

-- The expiry sweeper only ever looks at HELD rows ordered by expiry time.
CREATE INDEX bookings_held_expiry_idx ON bookings (hold_expires_at) WHERE status = 'HELD';

-- ---------------------------------------------------------------------------
-- Waitlist
-- ---------------------------------------------------------------------------

CREATE TABLE waitlist_entries (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id        BIGINT      NOT NULL REFERENCES users (id),
    barber_id          BIGINT      REFERENCES barbers (id),  -- NULL = any barber
    service_id         BIGINT      NOT NULL REFERENCES services (id),
    wait_date          DATE        NOT NULL,                 -- shop-local date
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    status             TEXT        NOT NULL
                       CHECK (status IN ('WAITING', 'OFFERED', 'BOOKED', 'CANCELLED')),
    offered_booking_id BIGINT      REFERENCES bookings (id)  -- the HELD booking made for this entry
);

-- One open entry per customer, barber choice, service and date. NULLS NOT DISTINCT makes
-- two "any barber" (NULL) entries count as duplicates.
CREATE UNIQUE INDEX waitlist_one_open_entry_uq
    ON waitlist_entries (customer_id, barber_id, service_id, wait_date) NULLS NOT DISTINCT
    WHERE status IN ('WAITING', 'OFFERED');

-- Finding the oldest WAITING entry for a date and service.
CREATE INDEX waitlist_lookup_idx
    ON waitlist_entries (wait_date, service_id, created_at)
    WHERE status = 'WAITING';

CREATE INDEX waitlist_offered_booking_idx ON waitlist_entries (offered_booking_id);

-- ---------------------------------------------------------------------------
-- Walk-in queue
-- ---------------------------------------------------------------------------

CREATE TABLE walkin_queue (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shop_id       BIGINT      NOT NULL REFERENCES shops (id),
    customer_name TEXT        NOT NULL,
    service_id    BIGINT      NOT NULL REFERENCES services (id),
    position      INTEGER     NOT NULL,          -- ticket number, increases per shop
    status        TEXT        NOT NULL CHECK (status IN ('WAITING', 'IN_CHAIR', 'DONE', 'LEFT')),
    joined_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    barber_id     BIGINT      REFERENCES barbers (id),  -- set when IN_CHAIR
    started_at    TIMESTAMPTZ,                          -- set when IN_CHAIR
    UNIQUE (shop_id, position)
);

CREATE INDEX walkin_queue_shop_status_idx ON walkin_queue (shop_id, status, position);

-- ---------------------------------------------------------------------------
-- Idempotency keys
-- response_status IS NULL means the first request is still in progress.
-- ---------------------------------------------------------------------------

CREATE TABLE idempotency_keys (
    user_id         BIGINT      NOT NULL REFERENCES users (id),
    key             TEXT        NOT NULL CHECK (length(key) BETWEEN 1 AND 255),
    request_hash    TEXT        NOT NULL,
    response_status INTEGER,
    response_body   TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, key)
);

-- The 24-hour cleanup job deletes by age.
CREATE INDEX idempotency_keys_created_idx ON idempotency_keys (created_at);
