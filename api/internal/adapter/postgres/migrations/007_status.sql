-- Food status: photos friends see for 24 hours, then deleted for good with everything below.
-- Viewers are account ids (friends come from the account service and may never have opened
-- EasyLife); views, reactions and replies are by local users.
CREATE TABLE status_audiences (
    user_id     uuid PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    mode        text NOT NULL CHECK (mode IN ('all', 'except', 'only')),
    people      uuid[] NOT NULL DEFAULT '{}',
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE status_posts (
    id          uuid PRIMARY KEY,
    author_id   uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    caption     text NOT NULL DEFAULT '',
    recipe_id   uuid REFERENCES recipes (id) ON DELETE SET NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    expires_at  timestamptz NOT NULL
);
CREATE INDEX status_posts_author ON status_posts (author_id, expires_at);
CREATE INDEX status_posts_expiry ON status_posts (expires_at);

CREATE TABLE status_viewers (
    post_id     uuid NOT NULL REFERENCES status_posts (id) ON DELETE CASCADE,
    account_id  uuid NOT NULL,
    PRIMARY KEY (post_id, account_id)
);
CREATE INDEX status_viewers_account ON status_viewers (account_id);

CREATE TABLE status_views (
    post_id     uuid NOT NULL REFERENCES status_posts (id) ON DELETE CASCADE,
    user_id     uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    reaction    text NOT NULL DEFAULT '',
    viewed_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (post_id, user_id)
);

CREATE TABLE status_replies (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id     uuid NOT NULL REFERENCES status_posts (id) ON DELETE CASCADE,
    user_id     uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    text        text NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX status_replies_post ON status_replies (post_id, created_at);
