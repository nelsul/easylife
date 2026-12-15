-- The recipe base: each recipe has an author and waits for an admin's approval to be public.
-- Ingredients are [{name, amount, optional}]; photos are the ids of the pictures in the bucket
-- (recipes/<recipe>/<photo>.jpg), in order.
CREATE TABLE recipes (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    author_id     uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title         text NOT NULL,
    summary       text NOT NULL DEFAULT '',
    servings      int NOT NULL DEFAULT 0 CHECK (servings BETWEEN 0 AND 50),
    minutes       int NOT NULL DEFAULT 0 CHECK (minutes BETWEEN 0 AND 1440),
    ingredients   jsonb NOT NULL,
    steps         text[] NOT NULL,
    photos        uuid[] NOT NULL DEFAULT '{}',
    status        text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'declined')),
    by_ai         boolean NOT NULL DEFAULT false,
    decline_note  text NOT NULL DEFAULT '',
    reviewed_by   uuid REFERENCES users (id) ON DELETE SET NULL,
    reviewed_at   timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX recipes_author ON recipes (author_id);
CREATE INDEX recipes_status ON recipes (status, updated_at);

-- Admins named in the app; the configured ones (RECIPE_ADMINS) aren't here.
CREATE TABLE recipe_admins (
    user_id     uuid PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    added_by    uuid REFERENCES users (id) ON DELETE SET NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
