package postgres

import (
	"context"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
)

// Houses is the usecase.HouseRepository on Postgres.
type Houses struct{ DB *pgxpool.Pool }

func (h *Houses) Create(ctx context.Context, name, ownerID string) (domain.House, error) {
	house := domain.House{Name: name, Role: domain.RoleOwner, MemberCount: 1, ExpiringDays: domain.DefaultExpiringDays}
	err := pgx.BeginFunc(ctx, h.DB, func(tx pgx.Tx) error {
		err := tx.QueryRow(ctx, `INSERT INTO houses (name, created_by) VALUES ($1, $2) RETURNING id, created_at`,
			name, ownerID).Scan(&house.ID, &house.CreatedAt)
		if err != nil {
			return err
		}
		if _, err = tx.Exec(ctx, `INSERT INTO house_members (house_id, user_id, role) VALUES ($1, $2, 'owner')`, house.ID, ownerID); err != nil {
			return err
		}
		_, err = tx.Exec(ctx, `INSERT INTO house_locations (house_id, kind) VALUES ($1, 'fridge'), ($1, 'freezer'), ($1, 'pantry')`, house.ID)
		return err
	})
	return house, err
}

const houseColumns = `h.id, h.name, h.created_at, m.role, h.expiring_days,
	(SELECT count(*) FROM house_members c WHERE c.house_id = h.id)`

func scanHouse(row pgx.Row) (domain.House, error) {
	var house domain.House
	var role string
	err := row.Scan(&house.ID, &house.Name, &house.CreatedAt, &role, &house.ExpiringDays, &house.MemberCount)
	house.Role = domain.Role(role)
	return house, err
}

func (h *Houses) ListForUser(ctx context.Context, userID string) ([]domain.House, error) {
	rows, err := h.DB.Query(ctx, `SELECT `+houseColumns+`
		FROM houses h JOIN house_members m ON m.house_id = h.id AND m.user_id = $1
		ORDER BY h.created_at, h.id`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.House{}
	for rows.Next() {
		house, err := scanHouse(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, house)
	}
	return out, rows.Err()
}

func (h *Houses) GetForUser(ctx context.Context, houseID, userID string) (domain.House, error) {
	house, err := scanHouse(h.DB.QueryRow(ctx, `SELECT `+houseColumns+`
		FROM houses h JOIN house_members m ON m.house_id = h.id AND m.user_id = $2
		WHERE h.id = $1`, houseID, userID))
	if isNoRows(err) || isBadUUID(err) {
		return domain.House{}, domain.ErrNotFound
	}
	return house, err
}

func (h *Houses) Rename(ctx context.Context, houseID, name string) error {
	_, err := h.DB.Exec(ctx, `UPDATE houses SET name = $2, updated_at = now() WHERE id = $1`, houseID, name)
	return err
}

func (h *Houses) SetExpiringDays(ctx context.Context, houseID string, days int) error {
	_, err := h.DB.Exec(ctx, `UPDATE houses SET expiring_days = $2, updated_at = now() WHERE id = $1`, houseID, days)
	return err
}

func (h *Houses) Delete(ctx context.Context, houseID string) error {
	_, err := h.DB.Exec(ctx, `DELETE FROM houses WHERE id = $1`, houseID)
	return err
}

func (h *Houses) Members(ctx context.Context, houseID string) ([]domain.Member, error) {
	rows, err := h.DB.Query(ctx, `
		SELECT u.id, u.account_id, u.name, u.handle, u.avatar_url, m.role, m.joined_at
		FROM house_members m JOIN users u ON u.id = m.user_id
		WHERE m.house_id = $1
		ORDER BY m.role = 'owner' DESC, m.joined_at, u.id`, houseID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.Member{}
	for rows.Next() {
		var m domain.Member
		var role string
		if err := rows.Scan(&m.User.ID, &m.User.AccountID, &m.User.Name, &m.User.Handle, &m.User.AvatarURL, &role, &m.JoinedAt); err != nil {
			return nil, err
		}
		m.Role = domain.Role(role)
		out = append(out, m)
	}
	return out, rows.Err()
}

func (h *Houses) RemoveMember(ctx context.Context, houseID, userID string) error {
	tag, err := h.DB.Exec(ctx, `DELETE FROM house_members WHERE house_id = $1 AND user_id = $2`, houseID, userID)
	if isBadUUID(err) || (err == nil && tag.RowsAffected() == 0) {
		return domain.ErrNotFound
	}
	return err
}
