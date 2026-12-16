-- Who joined (so the same customer can't be in a shop's queue twice at once).
-- Nullable: a future "barber adds a walk-in by name" feature wouldn't have an account.
ALTER TABLE walkin_queue ADD COLUMN customer_id BIGINT REFERENCES users (id);

CREATE UNIQUE INDEX walkin_one_active_entry_per_customer_uq
    ON walkin_queue (shop_id, customer_id)
    WHERE status IN ('WAITING', 'IN_CHAIR');

-- One person per chair: a barber can't have two customers IN_CHAIR at the same time.
CREATE UNIQUE INDEX walkin_one_in_chair_per_barber_uq
    ON walkin_queue (barber_id)
    WHERE status = 'IN_CHAIR';
