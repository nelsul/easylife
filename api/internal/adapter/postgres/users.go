package postgres

import (
	"context"
	"fmt"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
)

// Users is the usecase.UserRepository on Postgres.
type Users struct{ DB *pgxpool.Pool }

// Link returns the local user of an account, creating the row or refreshing its copy of the
// name, @ and photo. Most requests change nothing and write nothing.
func (u *Users) Link(ctx context.Context, acc domain.Account) (domain.User, error) {
	if acc.ID == "" || acc.Email == "" {
		return domain.User{}, fmt.Errorf("account %q without an email: can't link it", acc.ID)
	}
	user := domain.User{AccountID: acc.ID, Name: acc.Name, Handle: acc.Handle, AvatarURL: acc.AvatarURL}
	err := u.DB.QueryRow(ctx, `
		INSERT INTO users (account_id, email, name, handle, avatar_url) VALUES ($1, $2, $3, $4, $5)
		ON CONFLICT (account_id) DO UPDATE SET
			email = excluded.email, name = excluded.name, handle = excluded.handle,
			avatar_url = excluded.avatar_url, updated_at = now()
		WHERE (users.email, users.name, users.handle, users.avatar_url)
			IS DISTINCT FROM (excluded.email, excluded.name, excluded.handle, excluded.avatar_url)
		RETURNING id`, acc.ID, acc.Email, acc.Name, acc.Handle, acc.AvatarURL).Scan(&user.ID)
	if isNoRows(err) {
		// Nothing changed, so the upsert returned no row.
		err = u.DB.QueryRow(ctx, `SELECT id FROM users WHERE account_id = $1`, acc.ID).Scan(&user.ID)
	}
	if err != nil {
		return domain.User{}, err
	}
	return user, nil
}
