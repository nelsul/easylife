-- The price base: each purchase line's barcode (when valid), its generic name from the AI and
-- the key its prices are grouped by across houses (see domain.PriceKey). Lines confirmed before
-- keep their house's own name as the key, so they count only for their house.
ALTER TABLE purchase_items
    ADD COLUMN gtin text NOT NULL DEFAULT '' CHECK (gtin = '' OR gtin ~ '^[0-9]{14}$'),
    ADD COLUMN generic_name text NOT NULL DEFAULT '',
    ADD COLUMN price_key text NOT NULL DEFAULT '';

UPDATE purchase_items SET price_key = 'house:' || house_id || ':' || name_key WHERE price_key = '';

CREATE INDEX purchase_items_price_key ON purchase_items (price_key);
CREATE INDEX purchase_items_gtin ON purchase_items (gtin) WHERE gtin <> '';
