-- Shops. Those known by CNPJ are shared by every house (the same shop is the same row); a receipt
-- without a CNPJ makes a shop of its own house, by name.
CREATE TABLE markets (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    cnpj        text NOT NULL DEFAULT '' CHECK (cnpj = '' OR cnpj ~ '^[0-9]{14}$'),
    name        text NOT NULL CHECK (char_length(name) <= 120),
    house_id    uuid REFERENCES houses (id) ON DELETE CASCADE,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK ((cnpj = '') = (house_id IS NOT NULL))
);

CREATE UNIQUE INDEX markets_cnpj ON markets (cnpj) WHERE cnpj <> '';
CREATE UNIQUE INDEX markets_house_name ON markets (house_id, lower(name)) WHERE cnpj = '';

-- A receipt read but not yet reviewed. What was read is kept as JSON; the photo (photo_key) only
-- until the person confirms or discards the draft, or for 7 days.
CREATE TABLE receipt_drafts (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    house_id    uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    source      text NOT NULL CHECK (source IN ('photo', 'nfce')),
    data        jsonb NOT NULL,
    photo_key   text NOT NULL DEFAULT '',
    created_by  uuid NOT NULL REFERENCES users (id),
    created_at  timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX receipt_drafts_house ON receipt_drafts (house_id);
CREATE INDEX receipt_drafts_created ON receipt_drafts (created_at);

-- A confirmed receipt.
CREATE TABLE purchases (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    house_id      uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    market_id     uuid NOT NULL REFERENCES markets (id),
    source        text NOT NULL CHECK (source IN ('photo', 'nfce')),
    access_key    text NOT NULL DEFAULT '' CHECK (access_key = '' OR access_key ~ '^[0-9]{44}$'),
    purchased_at  timestamptz NOT NULL,
    total         numeric NOT NULL CHECK (total >= 0),
    created_by    uuid NOT NULL REFERENCES users (id),
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX purchases_house ON purchases (house_id, purchased_at DESC);
CREATE UNIQUE INDEX purchases_access_key ON purchases (house_id, access_key) WHERE access_key <> '';

-- The lines of a purchase: the price history. name_key (the name in lower case) groups a product.
CREATE TABLE purchase_items (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    purchase_id  uuid NOT NULL REFERENCES purchases (id) ON DELETE CASCADE,
    house_id     uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    position     int NOT NULL,
    raw_name     text NOT NULL DEFAULT '',
    name         text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 80),
    name_key     text NOT NULL,
    category     text NOT NULL,
    icon         text NOT NULL DEFAULT '',
    quantity     numeric,
    unit         text NOT NULL DEFAULT '',
    unit_price   numeric,
    total_price  numeric NOT NULL CHECK (total_price >= 0)
);

CREATE INDEX purchase_items_purchase ON purchase_items (purchase_id, position);
CREATE INDEX purchase_items_product ON purchase_items (house_id, name_key);
