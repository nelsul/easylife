-- Joining a house:
--   - the owner invites a friend (house_invites), who accepts or declines;
--   - someone with the house's link asks to join (house_requests), and the owner approves or declines.
CREATE TABLE house_invites (
    house_id    uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    user_id     uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    invited_by  uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (house_id, user_id)
);

CREATE INDEX house_invites_user ON house_invites (user_id);

CREATE TABLE house_requests (
    house_id    uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    user_id     uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (house_id, user_id)
);

CREATE INDEX house_requests_user ON house_requests (user_id);

-- One link per house. A new one replaces the old, which stops working; each lives 7 days.
CREATE TABLE house_links (
    house_id    uuid PRIMARY KEY REFERENCES houses (id) ON DELETE CASCADE,
    code        text NOT NULL UNIQUE CHECK (char_length(code) BETWEEN 6 AND 32),
    created_by  uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  timestamptz NOT NULL DEFAULT now(),
    expires_at  timestamptz NOT NULL
);
