-- Push notifications: the phones that get each person's pushes, and which expiry date each
-- stock item was already told about (told again when the date changes).
CREATE TABLE devices (
    token       text PRIMARY KEY,
    user_id     uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    sandbox     boolean NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX devices_user ON devices (user_id);

ALTER TABLE stock_items ADD COLUMN expiry_told date;
