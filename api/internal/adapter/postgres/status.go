package postgres

import (
	"context"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
)

// Status is the usecase.StatusRepository on Postgres.
type Status struct{ DB *pgxpool.Pool }

func (s *Status) Audience(ctx context.Context, userID string) (domain.Audience, bool, error) {
	var a domain.Audience
	var mode string
	err := s.DB.QueryRow(ctx, `SELECT mode, people::text[] FROM status_audiences WHERE user_id = $1`, userID).Scan(&mode, &a.People)
	if isNoRows(err) {
		return a, false, nil
	}
	a.Mode = domain.AudienceMode(mode)
	return a, err == nil, err
}

func (s *Status) SetAudience(ctx context.Context, userID string, a domain.Audience) error {
	people := a.People
	if people == nil {
		people = []string{}
	}
	_, err := s.DB.Exec(ctx, `INSERT INTO status_audiences (user_id, mode, people) VALUES ($1, $2, $3::uuid[])
		ON CONFLICT (user_id) DO UPDATE SET mode = $2, people = $3::uuid[], updated_at = now()`, userID, string(a.Mode), people)
	if isBadUUID(err) {
		return domain.ErrBadAudience
	}
	return err
}

func (s *Status) CreatePost(ctx context.Context, id, authorID, caption, recipeID string, viewers []string, createdAt time.Time) error {
	return pgx.BeginFunc(ctx, s.DB, func(tx pgx.Tx) error {
		var recipe any
		if recipeID != "" {
			recipe = recipeID
		}
		if _, err := tx.Exec(ctx, `INSERT INTO status_posts (id, author_id, caption, recipe_id, created_at, expires_at)
			VALUES ($1, $2, $3, $4, $5, $6)`, id, authorID, caption, recipe, createdAt, createdAt.Add(domain.StatusTTL)); err != nil {
			return err
		}
		_, err := tx.Exec(ctx, `INSERT INTO status_viewers (post_id, account_id) SELECT $1, unnest($2::uuid[]) ON CONFLICT DO NOTHING`, id, viewers)
		return err
	})
}

const postColumns = `p.id, p.caption, coalesce(p.recipe_id::text, ''), p.created_at, p.expires_at,
	u.id, u.account_id, u.name, u.handle, u.avatar_url`

func scanPost(row pgx.Row, extra ...any) (domain.StatusPost, error) {
	var p domain.StatusPost
	dest := append([]any{&p.ID, &p.Caption, &p.RecipeID, &p.CreatedAt, &p.ExpiresAt,
		&p.Author.ID, &p.Author.AccountID, &p.Author.Name, &p.Author.Handle, &p.Author.AvatarURL}, extra...)
	return p, row.Scan(dest...)
}

func (s *Status) Post(ctx context.Context, id string) (domain.StatusPost, error) {
	p, err := scanPost(s.DB.QueryRow(ctx, `SELECT `+postColumns+` FROM status_posts p JOIN users u ON u.id = p.author_id WHERE p.id = $1`, id))
	return p, notFound(err)
}

func (s *Status) MayView(ctx context.Context, postID, accountID string) (bool, error) {
	var ok bool
	err := s.DB.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM status_viewers WHERE post_id = $1 AND account_id = $2)`, postID, accountID).Scan(&ok)
	if isBadUUID(err) {
		return false, nil
	}
	return ok, err
}

func (s *Status) Feed(ctx context.Context, userID, accountID string, now time.Time) ([]domain.StatusPost, error) {
	rows, err := s.DB.Query(ctx, `SELECT `+postColumns+`, v.user_id IS NOT NULL, coalesce(v.reaction, '')
		FROM status_posts p JOIN users u ON u.id = p.author_id
		JOIN status_viewers sv ON sv.post_id = p.id AND sv.account_id = $2
		LEFT JOIN status_views v ON v.post_id = p.id AND v.user_id = $1
		WHERE p.expires_at > $3 AND p.author_id <> $1
		ORDER BY p.created_at`, userID, accountID, now)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.StatusPost
	for rows.Next() {
		var seen bool
		var reaction string
		p, err := scanPost(rows, &seen, &reaction)
		if err != nil {
			return nil, err
		}
		p.Seen, p.Reaction = seen, reaction
		out = append(out, p)
	}
	return out, rows.Err()
}

func (s *Status) Mine(ctx context.Context, authorID string, now time.Time) ([]domain.StatusPost, error) {
	rows, err := s.DB.Query(ctx, `SELECT `+postColumns+`, (SELECT count(*) FROM status_views v WHERE v.post_id = p.id)
		FROM status_posts p JOIN users u ON u.id = p.author_id
		WHERE p.author_id = $1 AND p.expires_at > $2 ORDER BY p.created_at`, authorID, now)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.StatusPost
	for rows.Next() {
		var n int
		p, err := scanPost(rows, &n)
		if err != nil {
			return nil, err
		}
		p.ViewCount = n
		out = append(out, p)
	}
	return out, rows.Err()
}

func (s *Status) DeletePost(ctx context.Context, id string) error {
	tag, err := s.DB.Exec(ctx, `DELETE FROM status_posts WHERE id = $1`, id)
	return one(err, tag.RowsAffected())
}

func (s *Status) View(ctx context.Context, postID, userID string) error {
	_, err := s.DB.Exec(ctx, `INSERT INTO status_views (post_id, user_id) VALUES ($1, $2) ON CONFLICT DO NOTHING`, postID, userID)
	return err
}

func (s *Status) React(ctx context.Context, postID, userID, emoji string) error {
	_, err := s.DB.Exec(ctx, `UPDATE status_views SET reaction = $3 WHERE post_id = $1 AND user_id = $2`, postID, userID, emoji)
	return err
}

func (s *Status) Reply(ctx context.Context, postID, userID, text string) (domain.StatusReply, error) {
	r := domain.StatusReply{Text: text}
	err := s.DB.QueryRow(ctx, `WITH r AS (INSERT INTO status_replies (post_id, user_id, text) VALUES ($1, $2, $3) RETURNING id, created_at)
		SELECT r.id, r.created_at, u.id, u.account_id, u.name, u.handle, u.avatar_url FROM r, users u WHERE u.id = $2`, postID, userID, text).
		Scan(&r.ID, &r.At, &r.User.ID, &r.User.AccountID, &r.User.Name, &r.User.Handle, &r.User.AvatarURL)
	return r, err
}

func (s *Status) Views(ctx context.Context, postID string) ([]domain.StatusView, error) {
	rows, err := s.DB.Query(ctx, `SELECT v.viewed_at, v.reaction, u.id, u.account_id, u.name, u.handle, u.avatar_url
		FROM status_views v JOIN users u ON u.id = v.user_id WHERE v.post_id = $1 ORDER BY v.viewed_at DESC`, postID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.StatusView
	for rows.Next() {
		var v domain.StatusView
		if err := rows.Scan(&v.At, &v.Reaction, &v.User.ID, &v.User.AccountID, &v.User.Name, &v.User.Handle, &v.User.AvatarURL); err != nil {
			return nil, err
		}
		out = append(out, v)
	}
	return out, rows.Err()
}

func (s *Status) Replies(ctx context.Context, postID string) ([]domain.StatusReply, error) {
	rows, err := s.DB.Query(ctx, `SELECT r.id, r.text, r.created_at, u.id, u.account_id, u.name, u.handle, u.avatar_url
		FROM status_replies r JOIN users u ON u.id = r.user_id WHERE r.post_id = $1 ORDER BY r.created_at`, postID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.StatusReply
	for rows.Next() {
		var r domain.StatusReply
		if err := rows.Scan(&r.ID, &r.Text, &r.At, &r.User.ID, &r.User.AccountID, &r.User.Name, &r.User.Handle, &r.User.AvatarURL); err != nil {
			return nil, err
		}
		out = append(out, r)
	}
	return out, rows.Err()
}

func (s *Status) DeleteExpired(ctx context.Context, now time.Time) ([]string, error) {
	rows, err := s.DB.Query(ctx, `DELETE FROM status_posts WHERE expires_at <= $1 RETURNING id`, now)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []string
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			return nil, err
		}
		out = append(out, id)
	}
	return out, rows.Err()
}
