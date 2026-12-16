-- Details for the shop pages: where the shop is and what it's like.
-- All nullable: a shop created through the API without them still works, the UI just shows less.
ALTER TABLE shops
    ADD COLUMN city    TEXT,
    ADD COLUMN area    TEXT,
    ADD COLUMN address TEXT,
    ADD COLUMN tagline TEXT;

-- Filtering the shop list by city ("Noida", "Delhi", "Gurugram").
CREATE INDEX shops_city_idx ON shops (city);

-- What a barber is known for, e.g. "Skin fades and beard design". Shown on the barber cards.
ALTER TABLE barbers
    ADD COLUMN specialty TEXT;
