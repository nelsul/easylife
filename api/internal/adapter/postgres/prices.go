package postgres

import (
	"context"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// Prices is the usecase.PriceRepository on Postgres: averages over every house's purchase lines.
type Prices struct{ DB *pgxpool.Pool }

// linePrice is one unit's price of a purchase line: its unit price, or its total when it was one
// of it (or no amount was read).
const linePrice = `coalesce(pi.unit_price, CASE WHEN pi.quantity IS NULL OR pi.quantity = 1 THEN pi.total_price END)`

func (p *Prices) HouseProducts(ctx context.Context, houseID string, nameKeys []string) (map[string]usecase.ProductRef, error) {
	rows, err := p.DB.Query(ctx, `SELECT DISTINCT ON (pi.name_key) pi.name_key, pi.price_key, coalesce(nullif(pi.generic_name, ''), pi.name)
		FROM purchase_items pi JOIN purchases p ON p.id = pi.purchase_id
		WHERE pi.house_id = $1 AND pi.name_key = ANY($2) AND pi.price_key <> ''
		ORDER BY pi.name_key, p.purchased_at DESC`, houseID, nameKeys)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := map[string]usecase.ProductRef{}
	for rows.Next() {
		var name string
		var ref usecase.ProductRef
		if err := rows.Scan(&name, &ref.Key, &ref.Name); err != nil {
			return nil, err
		}
		out[name] = ref
	}
	return out, rows.Err()
}

func (p *Prices) Products(ctx context.Context, houseID string, since time.Time) ([]usecase.ProductRef, error) {
	rows, err := p.DB.Query(ctx, `SELECT pi.price_key, min(pi.generic_name), count(*)
		FROM purchase_items pi JOIN purchases p ON p.id = pi.purchase_id JOIN markets m ON m.id = p.market_id
		WHERE pi.generic_name <> '' AND pi.price_key LIKE 'name:%' AND p.purchased_at >= $2
			AND (m.cnpj <> '' OR p.house_id = $1)
		GROUP BY pi.price_key`, houseID, since)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []usecase.ProductRef
	for rows.Next() {
		var ref usecase.ProductRef
		if err := rows.Scan(&ref.Key, &ref.Name, &ref.Samples); err != nil {
			return nil, err
		}
		out = append(out, ref)
	}
	return out, rows.Err()
}

func (p *Prices) PriceStats(ctx context.Context, houseID string, keys []string, since time.Time) ([]domain.PriceStat, error) {
	rows, err := p.DB.Query(ctx, `SELECT pi.price_key, m.id, m.cnpj, m.name, pi.unit,
			coalesce(sum(`+linePrice+`) FILTER (WHERE p.house_id = $1), 0), count(*) FILTER (WHERE p.house_id = $1),
			coalesce(sum(`+linePrice+`) FILTER (WHERE p.house_id <> $1), 0), count(*) FILTER (WHERE p.house_id <> $1),
			count(DISTINCT p.house_id) FILTER (WHERE p.house_id <> $1)
		FROM purchase_items pi JOIN purchases p ON p.id = pi.purchase_id JOIN markets m ON m.id = p.market_id
		WHERE pi.price_key = ANY($2) AND p.purchased_at >= $3 AND `+linePrice+` IS NOT NULL
			AND (m.cnpj <> '' OR p.house_id = $1)
		GROUP BY pi.price_key, m.id, m.cnpj, m.name, pi.unit`, houseID, keys, since)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.PriceStat
	for rows.Next() {
		var s domain.PriceStat
		var unit string
		if err := rows.Scan(&s.PriceKey, &s.Market.ID, &s.Market.CNPJ, &s.Market.Name, &unit,
			&s.OwnSum, &s.OwnN, &s.OtherSum, &s.OtherN, &s.OtherHouses); err != nil {
			return nil, err
		}
		s.Unit = domain.Unit(unit)
		out = append(out, s)
	}
	return out, rows.Err()
}
