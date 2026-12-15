package postgres

import (
	"context"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
)

// Joins is the usecase.JoinRepository on Postgres.
type Joins struct{ DB *pgxpool.Pool }

const stateCase = `CASE
	WHEN EXISTS (SELECT 1 FROM house_members WHERE house_id = $1 AND user_id = $2) THEN 'member'
	WHEN EXISTS (SELECT 1 FROM house_invites WHERE house_id = $1 AND user_id = $2) THEN 'invited'
	WHEN EXISTS (SELECT 1 FROM house_requests WHERE house_id = $1 AND user_id = $2) THEN 'requested'
	ELSE 'none' END`

func (j *Joins) State(ctx context.Context, houseID, userID string) (domain.JoinState, error) {
	var state string
	err := j.DB.QueryRow(ctx, `SELECT `+stateCase, houseID, userID).Scan(&state)
	if isBadUUID(err) {
		return domain.JoinNone, nil
	}
	return domain.JoinState(state), err
}

func (j *Joins) States(ctx context.Context, houseID string, accountIDs []string) (map[string]domain.JoinState, error) {
	out := map[string]domain.JoinState{}
	if len(accountIDs) == 0 {
		return out, nil
	}
	rows, err := j.DB.Query(ctx, `
		SELECT u.account_id, CASE
			WHEN m.user_id IS NOT NULL THEN 'member'
			WHEN i.user_id IS NOT NULL THEN 'invited'
			WHEN r.user_id IS NOT NULL THEN 'requested'
			ELSE 'none' END
		FROM users u
		LEFT JOIN house_members m ON m.house_id = $1 AND m.user_id = u.id
		LEFT JOIN house_invites i ON i.house_id = $1 AND i.user_id = u.id
		LEFT JOIN house_requests r ON r.house_id = $1 AND r.user_id = u.id
		WHERE u.account_id = ANY($2::uuid[])`, houseID, accountIDs)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var id, state string
		if err := rows.Scan(&id, &state); err != nil {
			return nil, err
		}
		out[id] = domain.JoinState(state)
	}
	return out, rows.Err()
}

func (j *Joins) Invite(ctx context.Context, houseID, userID, invitedBy string) error {
	_, err := j.DB.Exec(ctx, `INSERT INTO house_invites (house_id, user_id, invited_by) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING`,
		houseID, userID, invitedBy)
	return err
}

func (j *Joins) DeleteInvite(ctx context.Context, houseID, userID string) error {
	return j.deleteOne(ctx, `DELETE FROM house_invites WHERE house_id = $1 AND user_id = $2`, houseID, userID)
}

func (j *Joins) Request(ctx context.Context, houseID, userID string) error {
	_, err := j.DB.Exec(ctx, `INSERT INTO house_requests (house_id, user_id) VALUES ($1, $2) ON CONFLICT DO NOTHING`, houseID, userID)
	return err
}

func (j *Joins) DeleteRequest(ctx context.Context, houseID, userID string) error {
	return j.deleteOne(ctx, `DELETE FROM house_requests WHERE house_id = $1 AND user_id = $2`, houseID, userID)
}

func (j *Joins) deleteOne(ctx context.Context, sql string, args ...any) error {
	tag, err := j.DB.Exec(ctx, sql, args...)
	if isBadUUID(err) || (err == nil && tag.RowsAffected() == 0) {
		return domain.ErrNotFound
	}
	return err
}

func (j *Joins) AddMember(ctx context.Context, houseID, userID string) error {
	return pgx.BeginFunc(ctx, j.DB, func(tx pgx.Tx) error {
		if _, err := tx.Exec(ctx, `INSERT INTO house_members (house_id, user_id, role) VALUES ($1, $2, 'member') ON CONFLICT DO NOTHING`, houseID, userID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `DELETE FROM house_invites WHERE house_id = $1 AND user_id = $2`, houseID, userID); err != nil {
			return err
		}
		_, err := tx.Exec(ctx, `DELETE FROM house_requests WHERE house_id = $1 AND user_id = $2`, houseID, userID)
		return err
	})
}

const userColumns = `u.id, u.account_id, u.name, u.handle, u.avatar_url`

func scanUser(u *domain.User) []any {
	return []any{&u.ID, &u.AccountID, &u.Name, &u.Handle, &u.AvatarURL}
}

func (j *Joins) waiting(ctx context.Context, sql, houseID string) ([]domain.Waiting, error) {
	rows, err := j.DB.Query(ctx, sql, houseID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.Waiting{}
	for rows.Next() {
		var w domain.Waiting
		if err := rows.Scan(append(scanUser(&w.User), &w.CreatedAt)...); err != nil {
			return nil, err
		}
		out = append(out, w)
	}
	return out, rows.Err()
}

func (j *Joins) Waiting(ctx context.Context, houseID string) (invites, requests []domain.Waiting, err error) {
	invites, err = j.waiting(ctx, `SELECT `+userColumns+`, w.created_at FROM house_invites w JOIN users u ON u.id = w.user_id
		WHERE w.house_id = $1 ORDER BY w.created_at, u.id`, houseID)
	if err != nil {
		return nil, nil, err
	}
	requests, err = j.waiting(ctx, `SELECT `+userColumns+`, w.created_at FROM house_requests w JOIN users u ON u.id = w.user_id
		WHERE w.house_id = $1 ORDER BY w.created_at, u.id`, houseID)
	return invites, requests, err
}

// cardColumns are a house's card: its id, name, owner and how many people it has.
const cardColumns = `h.id, h.name, o.id, o.account_id, o.name, o.handle, o.avatar_url,
	(SELECT count(*) FROM house_members c WHERE c.house_id = h.id)`

const cardFrom = `houses h
	JOIN house_members om ON om.house_id = h.id AND om.role = 'owner'
	JOIN users o ON o.id = om.user_id`

func scanCard(c *domain.HouseCard) []any {
	return []any{&c.ID, &c.Name, &c.Owner.ID, &c.Owner.AccountID, &c.Owner.Name, &c.Owner.Handle, &c.Owner.AvatarURL, &c.MemberCount}
}

func (j *Joins) Card(ctx context.Context, houseID string) (domain.HouseCard, error) {
	var c domain.HouseCard
	err := j.DB.QueryRow(ctx, `SELECT `+cardColumns+` FROM `+cardFrom+` WHERE h.id = $1`, houseID).Scan(scanCard(&c)...)
	if isNoRows(err) || isBadUUID(err) {
		return c, domain.ErrNotFound
	}
	return c, err
}

func (j *Joins) InvitesFor(ctx context.Context, userID string) ([]domain.Invite, error) {
	rows, err := j.DB.Query(ctx, `SELECT `+cardColumns+`, `+userColumns+`, i.created_at
		FROM house_invites i JOIN `+cardFrom+` ON h.id = i.house_id
		JOIN users u ON u.id = i.invited_by
		WHERE i.user_id = $1
		ORDER BY i.created_at DESC, h.id`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.Invite{}
	for rows.Next() {
		var inv domain.Invite
		dest := append(scanCard(&inv.House), scanUser(&inv.InvitedBy)...)
		if err := rows.Scan(append(dest, &inv.CreatedAt)...); err != nil {
			return nil, err
		}
		out = append(out, inv)
	}
	return out, rows.Err()
}

func (j *Joins) SetLink(ctx context.Context, houseID string, link domain.Link, createdBy string) error {
	_, err := j.DB.Exec(ctx, `
		INSERT INTO house_links (house_id, code, created_by, expires_at) VALUES ($1, $2, $3, $4)
		ON CONFLICT (house_id) DO UPDATE SET code = excluded.code, created_by = excluded.created_by,
			created_at = now(), expires_at = excluded.expires_at`, houseID, link.Code, createdBy, link.ExpiresAt)
	return err
}

func (j *Joins) LinkOf(ctx context.Context, houseID string) (*domain.Link, error) {
	var l domain.Link
	err := j.DB.QueryRow(ctx, `SELECT code, expires_at FROM house_links WHERE house_id = $1`, houseID).Scan(&l.Code, &l.ExpiresAt)
	if isNoRows(err) || isBadUUID(err) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &l, nil
}

func (j *Joins) DeleteLink(ctx context.Context, houseID string) error {
	_, err := j.DB.Exec(ctx, `DELETE FROM house_links WHERE house_id = $1`, houseID)
	return err
}

func (j *Joins) HouseByCode(ctx context.Context, code string) (string, domain.Link, error) {
	var houseID string
	l := domain.Link{Code: code}
	err := j.DB.QueryRow(ctx, `SELECT house_id, expires_at FROM house_links WHERE code = $1`, code).Scan(&houseID, &l.ExpiresAt)
	if isNoRows(err) {
		return "", l, domain.ErrNotFound
	}
	return houseID, l, err
}
