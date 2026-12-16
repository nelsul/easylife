package postgres

import (
	"context"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
)

// Devices is the usecase.DeviceRepository on Postgres.
type Devices struct{ DB *pgxpool.Pool }

func (d *Devices) SaveDevice(ctx context.Context, dev domain.Device) error {
	_, err := d.DB.Exec(ctx, `INSERT INTO devices (token, user_id, sandbox) VALUES ($1, $2, $3)
		ON CONFLICT (token) DO UPDATE SET user_id = $2, sandbox = $3, updated_at = now()`, dev.Token, dev.UserID, dev.Sandbox)
	return err
}

func (d *Devices) DeleteDevice(ctx context.Context, userID, token string) error {
	_, err := d.DB.Exec(ctx, `DELETE FROM devices WHERE token = $1 AND user_id = $2`, token, userID)
	return err
}

func (d *Devices) ForgetDevice(ctx context.Context, token string) error {
	_, err := d.DB.Exec(ctx, `DELETE FROM devices WHERE token = $1`, token)
	return err
}

func (d *Devices) Devices(ctx context.Context, userIDs []string) ([]domain.Device, error) {
	rows, err := d.DB.Query(ctx, `SELECT user_id, token, sandbox FROM devices WHERE user_id = ANY($1::uuid[]) ORDER BY created_at`, userIDs)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.Device
	for rows.Next() {
		var dev domain.Device
		if err := rows.Scan(&dev.UserID, &dev.Token, &dev.Sandbox); err != nil {
			return nil, err
		}
		out = append(out, dev)
	}
	return out, rows.Err()
}

func (s *Stock) ClaimExpiring(ctx context.Context, today time.Time) ([]domain.ExpiringItem, error) {
	rows, err := s.DB.Query(ctx, `
		WITH told AS (
			UPDATE stock_items s SET expiry_told = s.expires_on
			FROM houses h
			WHERE h.id = s.house_id AND s.expires_on IS NOT NULL
				AND s.expires_on BETWEEN $1::date AND $1::date + h.expiring_days
				AND s.expiry_told IS DISTINCT FROM s.expires_on
			RETURNING s.house_id, h.name AS house, s.name, s.expires_on)
		SELECT house_id, house, name FROM told ORDER BY house_id, expires_on, name`, today.Format(time.DateOnly))
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.ExpiringItem
	for rows.Next() {
		var it domain.ExpiringItem
		if err := rows.Scan(&it.HouseID, &it.House, &it.Name); err != nil {
			return nil, err
		}
		out = append(out, it)
	}
	return out, rows.Err()
}
