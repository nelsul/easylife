-- How many days before its expiry date an item counts as expiring, per house.
ALTER TABLE houses ADD COLUMN expiring_days int NOT NULL DEFAULT 3 CHECK (expiring_days BETWEEN 0 AND 30);

-- Where items are kept. Every house has a fridge, a freezer and a pantry (named by the apps, in
-- the person's language); people add their own places, with a name.
CREATE TABLE house_locations (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    house_id    uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    kind        text NOT NULL CHECK (kind IN ('fridge', 'freezer', 'pantry', 'custom')),
    name        text NOT NULL DEFAULT '' CHECK (char_length(name) <= 40),
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK ((kind = 'custom') = (name <> ''))
);

CREATE UNIQUE INDEX house_locations_built_in ON house_locations (house_id, kind) WHERE kind <> 'custom';

INSERT INTO house_locations (house_id, kind)
SELECT h.id, k.kind FROM houses h CROSS JOIN (VALUES ('fridge'), ('freezer'), ('pantry')) AS k (kind);

-- Pictures people took for an item's icon, kept in the bucket under houses/<house>/photos/<id>.jpg.
CREATE TABLE photos (
    id          uuid PRIMARY KEY,
    house_id    uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    created_by  uuid NOT NULL REFERENCES users (id),
    created_at  timestamptz NOT NULL DEFAULT now()
);

-- What a house has. Every field but the name is optional.
CREATE TABLE stock_items (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    house_id      uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    name          text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 80),
    category      text NOT NULL,
    icon          text NOT NULL DEFAULT '',
    quantity      numeric,
    unit          text NOT NULL DEFAULT '',
    location_id   uuid REFERENCES house_locations (id) ON DELETE SET NULL,
    expires_on    date,
    min_quantity  numeric,
    marked_low    boolean NOT NULL DEFAULT false,
    created_by    uuid NOT NULL REFERENCES users (id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX stock_items_house ON stock_items (house_id);

-- What a house needs to buy. An item may restock a stock item (stock_item_id).
CREATE TABLE list_items (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    house_id       uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    name           text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 80),
    category       text NOT NULL,
    icon           text NOT NULL DEFAULT '',
    quantity       numeric,
    unit           text NOT NULL DEFAULT '',
    in_cart        boolean NOT NULL DEFAULT false,
    stock_item_id  uuid REFERENCES stock_items (id) ON DELETE SET NULL,
    added_by       uuid NOT NULL REFERENCES users (id),
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX list_items_house ON list_items (house_id);
