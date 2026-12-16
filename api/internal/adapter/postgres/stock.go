package postgres

import (
	"context"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// Stock is the usecase.StockRepository on Postgres.
type Stock struct{ DB *pgxpool.Pool }

// notFound turns "no row" and malformed ids into domain.ErrNotFound.
func notFound(err error) error {
	if isNoRows(err) || isBadUUID(err) {
		return domain.ErrNotFound
	}
	return err
}

// one checks that a write touched a row of this house.
func one(err error, rows int64) error {
	if isBadUUID(err) || (err == nil && rows == 0) {
		return domain.ErrNotFound
	}
	return err
}

// Places

func (s *Stock) Locations(ctx context.Context, houseID string) ([]domain.Location, error) {
	rows, err := s.DB.Query(ctx, `SELECT id, kind, name FROM house_locations WHERE house_id = $1
		ORDER BY array_position(ARRAY['fridge', 'freezer', 'pantry', 'custom'], kind), lower(name), created_at`, houseID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.Location{}
	for rows.Next() {
		var l domain.Location
		var kind string
		if err := rows.Scan(&l.ID, &kind, &l.Name); err != nil {
			return nil, err
		}
		l.Kind = domain.LocationKind(kind)
		out = append(out, l)
	}
	return out, rows.Err()
}

func (s *Stock) AddLocation(ctx context.Context, houseID, name string) (domain.Location, error) {
	l := domain.Location{Kind: domain.LocationCustom, Name: name}
	err := s.DB.QueryRow(ctx, `INSERT INTO house_locations (house_id, kind, name) VALUES ($1, 'custom', $2) RETURNING id`, houseID, name).Scan(&l.ID)
	return l, err
}

func (s *Stock) Location(ctx context.Context, houseID, locationID string) (domain.Location, error) {
	l := domain.Location{ID: locationID}
	var kind string
	err := s.DB.QueryRow(ctx, `SELECT kind, name FROM house_locations WHERE house_id = $1 AND id = $2`, houseID, locationID).Scan(&kind, &l.Name)
	l.Kind = domain.LocationKind(kind)
	return l, notFound(err)
}

func (s *Stock) RenameLocation(ctx context.Context, houseID, locationID, name string) error {
	tag, err := s.DB.Exec(ctx, `UPDATE house_locations SET name = $3 WHERE house_id = $1 AND id = $2 AND kind = 'custom'`, houseID, locationID, name)
	return one(err, tag.RowsAffected())
}

func (s *Stock) DeleteLocation(ctx context.Context, houseID, locationID string) error {
	tag, err := s.DB.Exec(ctx, `DELETE FROM house_locations WHERE house_id = $1 AND id = $2 AND kind = 'custom'`, houseID, locationID)
	return one(err, tag.RowsAffected())
}

// Stock

const stockColumns = `id, name, category, icon, quantity, unit, coalesce(location_id::text, ''), expires_on,
	min_quantity, marked_low, updated_at`

func scanStock(row pgx.Row) (domain.StockItem, error) {
	var it domain.StockItem
	var category, unit string
	err := row.Scan(&it.ID, &it.Name, &category, &it.Icon, &it.Quantity, &unit, &it.LocationID, &it.ExpiresOn,
		&it.MinQuantity, &it.MarkedLow, &it.UpdatedAt)
	it.Category, it.Unit = domain.Category(category), domain.Unit(unit)
	return it, err
}

func collectStock(rows pgx.Rows, err error) ([]domain.StockItem, error) {
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.StockItem{}
	for rows.Next() {
		it, err := scanStock(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, it)
	}
	return out, rows.Err()
}

func (s *Stock) Stock(ctx context.Context, houseID string) ([]domain.StockItem, error) {
	return collectStock(s.DB.Query(ctx, `SELECT `+stockColumns+` FROM stock_items WHERE house_id = $1 ORDER BY lower(name), id`, houseID))
}

func (s *Stock) StockItem(ctx context.Context, houseID, itemID string) (domain.StockItem, error) {
	it, err := scanStock(s.DB.QueryRow(ctx, `SELECT `+stockColumns+` FROM stock_items WHERE house_id = $1 AND id = $2`, houseID, itemID))
	return it, notFound(err)
}

func (s *Stock) FindStock(ctx context.Context, houseID, name string) (*domain.StockItem, error) {
	it, err := scanStock(s.DB.QueryRow(ctx, `SELECT `+stockColumns+` FROM stock_items
		WHERE house_id = $1 AND lower(name) = lower($2) ORDER BY updated_at DESC LIMIT 1`, houseID, name))
	if isNoRows(err) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &it, nil
}

// nullable turns an empty id into NULL.
func nullable(id string) any {
	if id == "" {
		return nil
	}
	return id
}

// date keeps only the day of an expiry date.
func date(t *time.Time) any {
	if t == nil {
		return nil
	}
	return t.Format(time.DateOnly)
}

func addStock(ctx context.Context, q pgx.Tx, houseID string, it domain.StockItem, by string) (domain.StockItem, error) {
	return scanStock(q.QueryRow(ctx, `INSERT INTO stock_items
		(house_id, name, category, icon, quantity, unit, location_id, expires_on, min_quantity, marked_low, created_by)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11) RETURNING `+stockColumns,
		houseID, it.Name, it.Category, it.Icon, it.Quantity, it.Unit, nullable(it.LocationID), date(it.ExpiresOn),
		it.MinQuantity, it.MarkedLow, by))
}

func updateStock(ctx context.Context, q pgx.Tx, houseID string, it domain.StockItem) (domain.StockItem, error) {
	out, err := scanStock(q.QueryRow(ctx, `UPDATE stock_items SET name = $3, category = $4, icon = $5, quantity = $6,
		unit = $7, location_id = $8, expires_on = $9, min_quantity = $10, marked_low = $11, updated_at = now()
		WHERE house_id = $1 AND id = $2 RETURNING `+stockColumns,
		houseID, it.ID, it.Name, it.Category, it.Icon, it.Quantity, it.Unit, nullable(it.LocationID), date(it.ExpiresOn),
		it.MinQuantity, it.MarkedLow))
	return out, notFound(err)
}

func (s *Stock) AddStock(ctx context.Context, houseID string, it domain.StockItem, by string) (out domain.StockItem, err error) {
	err = pgx.BeginFunc(ctx, s.DB, func(tx pgx.Tx) error {
		out, err = addStock(ctx, tx, houseID, it, by)
		return err
	})
	return out, err
}

func (s *Stock) UpdateStock(ctx context.Context, houseID string, it domain.StockItem) (out domain.StockItem, err error) {
	err = pgx.BeginFunc(ctx, s.DB, func(tx pgx.Tx) error {
		out, err = updateStock(ctx, tx, houseID, it)
		return err
	})
	return out, err
}

func (s *Stock) DeleteStock(ctx context.Context, houseID, itemID string) error {
	tag, err := s.DB.Exec(ctx, `DELETE FROM stock_items WHERE house_id = $1 AND id = $2`, houseID, itemID)
	return one(err, tag.RowsAffected())
}

// The shopping list

const listColumns = `l.id, l.name, l.category, l.icon, l.quantity, l.unit, l.in_cart, coalesce(l.stock_item_id::text, ''),
	l.created_at, ` + userColumns

const listFrom = `list_items l JOIN users u ON u.id = l.added_by`

func scanList(row pgx.Row) (domain.ListItem, error) {
	var it domain.ListItem
	var category, unit string
	dest := []any{&it.ID, &it.Name, &category, &it.Icon, &it.Quantity, &unit, &it.InCart, &it.StockItemID, &it.CreatedAt}
	err := row.Scan(append(dest, scanUser(&it.AddedBy)...)...)
	it.Category, it.Unit = domain.Category(category), domain.Unit(unit)
	return it, err
}

func (s *Stock) List(ctx context.Context, houseID string) ([]domain.ListItem, error) {
	rows, err := s.DB.Query(ctx, `SELECT `+listColumns+` FROM `+listFrom+` WHERE l.house_id = $1 ORDER BY l.created_at, l.id`, houseID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.ListItem{}
	for rows.Next() {
		it, err := scanList(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, it)
	}
	return out, rows.Err()
}

func (s *Stock) ListItem(ctx context.Context, houseID, itemID string) (domain.ListItem, error) {
	it, err := scanList(s.DB.QueryRow(ctx, `SELECT `+listColumns+` FROM `+listFrom+` WHERE l.house_id = $1 AND l.id = $2`, houseID, itemID))
	return it, notFound(err)
}

func (s *Stock) ListItemForStock(ctx context.Context, houseID, stockItemID string) (*domain.ListItem, error) {
	it, err := scanList(s.DB.QueryRow(ctx, `SELECT `+listColumns+` FROM `+listFrom+`
		WHERE l.house_id = $1 AND l.stock_item_id = $2 LIMIT 1`, houseID, stockItemID))
	if isNoRows(err) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &it, nil
}

func (s *Stock) AddToList(ctx context.Context, houseID string, it domain.ListItem, by string) (domain.ListItem, error) {
	var id string
	err := s.DB.QueryRow(ctx, `INSERT INTO list_items (house_id, name, category, icon, quantity, unit, stock_item_id, added_by)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8) RETURNING id`,
		houseID, it.Name, it.Category, it.Icon, it.Quantity, it.Unit, nullable(it.StockItemID), by).Scan(&id)
	if err != nil {
		return it, err
	}
	return s.ListItem(ctx, houseID, id)
}

func (s *Stock) UpdateListItem(ctx context.Context, houseID string, it domain.ListItem) (domain.ListItem, error) {
	tag, err := s.DB.Exec(ctx, `UPDATE list_items SET name = $3, category = $4, icon = $5, quantity = $6, unit = $7,
		stock_item_id = $8, updated_at = now() WHERE house_id = $1 AND id = $2`,
		houseID, it.ID, it.Name, it.Category, it.Icon, it.Quantity, it.Unit, nullable(it.StockItemID))
	if err := one(err, tag.RowsAffected()); err != nil {
		return it, err
	}
	return s.ListItem(ctx, houseID, it.ID)
}

func (s *Stock) SetInCart(ctx context.Context, houseID, itemID string, inCart bool) error {
	tag, err := s.DB.Exec(ctx, `UPDATE list_items SET in_cart = $3, updated_at = now() WHERE house_id = $1 AND id = $2`, houseID, itemID, inCart)
	return one(err, tag.RowsAffected())
}

func (s *Stock) DeleteListItem(ctx context.Context, houseID, itemID string) error {
	tag, err := s.DB.Exec(ctx, `DELETE FROM list_items WHERE house_id = $1 AND id = $2`, houseID, itemID)
	return one(err, tag.RowsAffected())
}

func (s *Stock) FinishShopping(ctx context.Context, houseID string, moves []usecase.StockMove, by string) error {
	return pgx.BeginFunc(ctx, s.DB, func(tx pgx.Tx) error {
		for _, m := range moves {
			if m.Update != nil {
				if _, err := updateStock(ctx, tx, houseID, *m.Update); err != nil {
					return err
				}
			}
			if m.New != nil {
				if _, err := addStock(ctx, tx, houseID, *m.New, by); err != nil {
					return err
				}
			}
			if _, err := tx.Exec(ctx, `DELETE FROM list_items WHERE house_id = $1 AND id = $2`, houseID, m.ListItemID); err != nil {
				return err
			}
		}
		return nil
	})
}

// Photos

func (s *Stock) AddPhoto(ctx context.Context, houseID, photoID, by string) error {
	_, err := s.DB.Exec(ctx, `INSERT INTO photos (id, house_id, created_by) VALUES ($1, $2, $3)`, photoID, houseID, by)
	return err
}

func (s *Stock) PhotoKeySuffix(ctx context.Context, houseID, photoID string) (string, bool, error) {
	var suffix string
	err := s.DB.QueryRow(ctx, `SELECT key_suffix FROM photos WHERE house_id = $1 AND id = $2`, houseID, photoID).Scan(&suffix)
	if isNoRows(err) || isBadUUID(err) {
		return "", false, nil
	}
	return suffix, err == nil, err
}

func (s *Stock) PhotoInHouse(ctx context.Context, houseID, photoID string) (bool, error) {
	var in bool
	err := s.DB.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM photos WHERE house_id = $1 AND id = $2)`, houseID, photoID).Scan(&in)
	if isBadUUID(err) {
		return false, nil
	}
	return in, err
}
