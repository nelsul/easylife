-- People come from the account service (github.com/nelsul/accounts). Each account that opens
-- EasyLife gets a local row, with a copy of its name, @ and photo, so houses and members can
-- point at people with foreign keys.
CREATE TABLE users (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    account_id  uuid NOT NULL UNIQUE,
    email       text NOT NULL,
    name        text NOT NULL DEFAULT '',
    handle      text NOT NULL DEFAULT '',
    avatar_url  text NOT NULL DEFAULT '',
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);

-- A house is a home shared by its members, with its own stock, shopping list and spending.
CREATE TABLE houses (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name        text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 60),
    created_by  uuid NOT NULL REFERENCES users (id),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);

-- Who is in a house. Exactly one owner, the person who created it.
CREATE TABLE house_members (
    house_id   uuid NOT NULL REFERENCES houses (id) ON DELETE CASCADE,
    user_id    uuid NOT NULL REFERENCES users (id),
    role       text NOT NULL CHECK (role IN ('owner', 'member')),
    joined_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (house_id, user_id)
);

CREATE INDEX house_members_user ON house_members (user_id);
CREATE UNIQUE INDEX house_members_one_owner ON house_members (house_id) WHERE role = 'owner';
