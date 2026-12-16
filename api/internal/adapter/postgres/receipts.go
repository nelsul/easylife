package postgres

import (
	"context"
	"encoding/json"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// Receipts is the usecase.ReceiptRepository on Postgres.
type Receipts struct{ DB *pgxpool.Pool }

// draftData is a draft's read receipt as stored in receipt_drafts.data.
type draftData struct {
	MarketName  string      `json:"market_name"`
	MarketCNPJ  string      `json:"market_cnpj"`
	PurchasedAt *time.Time  `json:"purchased_at"`
	Total       *float64    `json:"total"`
	AccessKey   string      `json:"access_key"`
	Lines       []draftLine `json:"lines"`
}

type draftLine struct {
	RawName    string   `json:"raw_name"`
	Name       string   `json:"name"`
	Category   string   `json:"category"`
	Icon       string   `json:"icon"`
	Quantity   *float64 `json:"quantity"`
	Unit       string   `json:"unit"`
	UnitPrice  *float64 `json:"unit_price"`
	TotalPrice float64  `json:"total_price"`
	ToStock    bool     `json:"to_stock"`
	// The price base's: kept from the reading to the confirmation.
	GTIN        string `json:"gtin,omitempty"`
	GenericName string `json:"generic_name,omitempty"`
}

func toData(r domain.ReceiptRead) draftData {
	d := draftData{MarketName: r.MarketName, MarketCNPJ: r.MarketCNPJ, PurchasedAt: r.PurchasedAt, Total: r.Total, AccessKey: r.AccessKey}
	for _, l := range r.Lines {
		d.Lines = append(d.Lines, draftLine{RawName: l.RawName, Name: l.Name, Category: string(l.Category), Icon: l.Icon,
			Quantity: l.Quantity, Unit: string(l.Unit), UnitPrice: l.UnitPrice, TotalPrice: l.TotalPrice, ToStock: l.ToStock,
			GTIN: l.GTIN, GenericName: l.GenericName})
	}
	return d
}

func (d draftData) read() domain.ReceiptRead {
	r := domain.ReceiptRead{MarketName: d.MarketName, MarketCNPJ: d.MarketCNPJ, PurchasedAt: d.PurchasedAt, Total: d.Total, AccessKey: d.AccessKey}
	for _, l := range d.Lines {
		r.Lines = append(r.Lines, domain.ReceiptLine{RawName: l.RawName,
			ItemFields: domain.ItemFields{Name: l.Name, Category: domain.Category(l.Category), Icon: l.Icon, Quantity: l.Quantity, Unit: domain.Unit(l.Unit)},
			UnitPrice:  l.UnitPrice, TotalPrice: l.TotalPrice, ToStock: l.ToStock, GTIN: l.GTIN, GenericName: l.GenericName})
	}
	return r
}

const draftColumns = `d.id, d.source, d.data, d.photo_key, d.created_at, ` + userColumns

func scanDraft(row pgx.Row) (domain.ReceiptDraft, string, error) {
	var d domain.ReceiptDraft
	var source, photoKey string
	var data []byte
	dest := []any{&d.ID, &source, &data, &photoKey, &d.CreatedAt}
	if err := row.Scan(append(dest, scanUser(&d.CreatedBy)...)...); err != nil {
		return d, "", err
	}
	var stored draftData
	if err := json.Unmarshal(data, &stored); err != nil {
		return d, "", err
	}
	d.Source, d.ReceiptRead, d.HasPhoto = domain.ReceiptSource(source), stored.read(), photoKey != ""
	return d, photoKey, nil
}

func (r *Receipts) SaveDraft(ctx context.Context, houseID string, d domain.ReceiptDraft, photoKey, by string) (domain.ReceiptDraft, error) {
	data, err := json.Marshal(toData(d.ReceiptRead))
	if err != nil {
		return d, err
	}
	var id string
	if err := r.DB.QueryRow(ctx, `INSERT INTO receipt_drafts (house_id, source, data, photo_key, created_by) VALUES ($1, $2, $3, $4, $5) RETURNING id`,
		houseID, d.Source, data, photoKey, by).Scan(&id); err != nil {
		return d, err
	}
	out, _, err := r.Draft(ctx, houseID, id)
	return out, err
}

func (r *Receipts) Draft(ctx context.Context, houseID, draftID string) (domain.ReceiptDraft, string, error) {
	d, key, err := scanDraft(r.DB.QueryRow(ctx, `SELECT `+draftColumns+` FROM receipt_drafts d JOIN users u ON u.id = d.created_by
		WHERE d.house_id = $1 AND d.id = $2`, houseID, draftID))
	return d, key, notFound(err)
}

func (r *Receipts) Drafts(ctx context.Context, houseID string) ([]domain.ReceiptDraft, error) {
	rows, err := r.DB.Query(ctx, `SELECT `+draftColumns+` FROM receipt_drafts d JOIN users u ON u.id = d.created_by
		WHERE d.house_id = $1 ORDER BY d.created_at DESC`, houseID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.ReceiptDraft{}
	for rows.Next() {
		d, _, err := scanDraft(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, d)
	}
	return out, rows.Err()
}

func (r *Receipts) DeleteDraft(ctx context.Context, houseID, draftID string) (string, error) {
	var key string
	err := r.DB.QueryRow(ctx, `DELETE FROM receipt_drafts WHERE house_id = $1 AND id = $2 RETURNING photo_key`, houseID, draftID).Scan(&key)
	return key, notFound(err)
}

func (r *Receipts) ExpiredDrafts(ctx context.Context, before time.Time) ([]string, error) {
	rows, err := r.DB.Query(ctx, `DELETE FROM receipt_drafts WHERE created_at < $1 RETURNING photo_key`, before)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var keys []string
	for rows.Next() {
		var k string
		if err := rows.Scan(&k); err != nil {
			return nil, err
		}
		if k != "" {
			keys = append(keys, k)
		}
	}
	return keys, rows.Err()
}

func (r *Receipts) HasPurchase(ctx context.Context, houseID, accessKey string) (bool, error) {
	var has bool
	err := r.DB.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM purchases WHERE house_id = $1 AND access_key = $2)`, houseID, accessKey).Scan(&has)
	return has, err
}

// market finds or makes the purchase's shop: by CNPJ for everyone, else by name in the house.
func market(ctx context.Context, tx pgx.Tx, houseID string, m domain.Market) (string, error) {
	var id string
	if m.CNPJ != "" {
		err := tx.QueryRow(ctx, `INSERT INTO markets (cnpj, name) VALUES ($1, $2)
			ON CONFLICT (cnpj) WHERE cnpj <> '' DO UPDATE SET name = CASE WHEN excluded.name <> '' THEN excluded.name ELSE markets.name END
			RETURNING id`, m.CNPJ, m.Name).Scan(&id)
		return id, err
	}
	name := m.Name
	if name == "" {
		name = "?"
	}
	err := tx.QueryRow(ctx, `INSERT INTO markets (name, house_id) VALUES ($1, $2)
		ON CONFLICT (house_id, lower(name)) WHERE cnpj = '' DO UPDATE SET name = excluded.name
		RETURNING id`, name, houseID).Scan(&id)
	return id, err
}

func (r *Receipts) ConfirmPurchase(ctx context.Context, houseID, draftID string, p domain.Purchase, accessKey string,
	lines []domain.ReceiptLine, moves []usecase.StockMove, listIDs []string, by string) (domain.Purchase, error) {
	var id string
	err := pgx.BeginFunc(ctx, r.DB, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `DELETE FROM receipt_drafts WHERE house_id = $1 AND id = $2`, houseID, draftID)
		if err := one(err, tag.RowsAffected()); err != nil {
			return err // confirmed twice, or discarded meanwhile
		}
		marketID, err := market(ctx, tx, houseID, p.Market)
		if err != nil {
			return err
		}
		err = tx.QueryRow(ctx, `INSERT INTO purchases (house_id, market_id, source, access_key, purchased_at, total, created_by)
			VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING id`, houseID, marketID, p.Source, accessKey, p.PurchasedAt, p.Total, by).Scan(&id)
		if err != nil {
			if isUnique(err) {
				return domain.ErrReceiptAdded
			}
			return err
		}
		for i, l := range lines {
			if _, err := tx.Exec(ctx, `INSERT INTO purchase_items (purchase_id, house_id, position, raw_name, name, name_key, category, icon,
				quantity, unit, unit_price, total_price, gtin, generic_name, price_key)
				VALUES ($1, $2, $3, $4, $5, lower($5), $6, $7, $8, $9, $10, $11, $12, $13, $14)`,
				id, houseID, i, l.RawName, l.Name, l.Category, l.Icon, l.Quantity, l.Unit, l.UnitPrice, l.TotalPrice,
				l.GTIN, l.GenericName, l.PriceKey); err != nil {
				return err
			}
		}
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
		}
		if len(listIDs) > 0 {
			if _, err := tx.Exec(ctx, `DELETE FROM list_items WHERE house_id = $1 AND id = ANY($2::uuid[])`, houseID, listIDs); err != nil {
				return err
			}
		}
		return nil
	})
	if err != nil {
		return domain.Purchase{}, err
	}
	out, _, err := r.Purchase(ctx, houseID, id)
	return out, err
}

const purchaseColumns = `p.id, p.source, m.id, m.cnpj, m.name, p.purchased_at, p.total,
	(SELECT count(*) FROM purchase_items i WHERE i.purchase_id = p.id), ` + userColumns

const purchaseFrom = `purchases p JOIN markets m ON m.id = p.market_id JOIN users u ON u.id = p.created_by`

func scanPurchase(row pgx.Row) (domain.Purchase, error) {
	var p domain.Purchase
	var source string
	dest := []any{&p.ID, &source, &p.Market.ID, &p.Market.CNPJ, &p.Market.Name, &p.PurchasedAt, &p.Total, &p.ItemCount}
	err := row.Scan(append(dest, scanUser(&p.CreatedBy)...)...)
	p.Source = domain.ReceiptSource(source)
	return p, err
}

func (r *Receipts) Purchases(ctx context.Context, houseID string, limit int) ([]domain.Purchase, error) {
	rows, err := r.DB.Query(ctx, `SELECT `+purchaseColumns+` FROM `+purchaseFrom+`
		WHERE p.house_id = $1 ORDER BY p.purchased_at DESC, p.id LIMIT $2`, houseID, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.Purchase{}
	for rows.Next() {
		p, err := scanPurchase(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, p)
	}
	return out, rows.Err()
}

func (r *Receipts) Purchase(ctx context.Context, houseID, purchaseID string) (domain.Purchase, []domain.PurchaseItem, error) {
	p, err := scanPurchase(r.DB.QueryRow(ctx, `SELECT `+purchaseColumns+` FROM `+purchaseFrom+` WHERE p.house_id = $1 AND p.id = $2`, houseID, purchaseID))
	if err != nil {
		return p, nil, notFound(err)
	}
	rows, err := r.DB.Query(ctx, `SELECT raw_name, name, category, icon, quantity, unit, unit_price, total_price
		FROM purchase_items WHERE purchase_id = $1 ORDER BY position`, purchaseID)
	if err != nil {
		return p, nil, err
	}
	defer rows.Close()
	items := []domain.PurchaseItem{}
	for rows.Next() {
		var it domain.PurchaseItem
		var category, unit string
		if err := rows.Scan(&it.RawName, &it.Name, &category, &it.Icon, &it.Quantity, &unit, &it.UnitPrice, &it.TotalPrice); err != nil {
			return p, nil, err
		}
		it.Category, it.Unit = domain.Category(category), domain.Unit(unit)
		items = append(items, it)
	}
	return p, items, rows.Err()
}

func (r *Receipts) KnownNames(ctx context.Context, houseID string) ([]string, error) {
	rows, err := r.DB.Query(ctx, `SELECT name FROM (
			SELECT DISTINCT ON (lower(name)) name FROM stock_items WHERE house_id = $1
			UNION
			SELECT DISTINCT ON (name_key) name FROM purchase_items WHERE house_id = $1
		) n ORDER BY name LIMIT 400`, houseID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []string
	seen := map[string]bool{}
	for rows.Next() {
		var n string
		if err := rows.Scan(&n); err != nil {
			return nil, err
		}
		if k := strings.ToLower(n); !seen[k] {
			seen[k] = true
			out = append(out, n)
		}
	}
	return out, rows.Err()
}

const pointColumns = `p.id, m.id, m.cnpj, m.name, p.purchased_at, i.quantity, i.unit, i.unit_price, i.total_price`

func scanPoint(row pgx.Row, extra ...any) (domain.PricePoint, error) {
	var pt domain.PricePoint
	var unit string
	dest := []any{&pt.PurchaseID, &pt.Market.ID, &pt.Market.CNPJ, &pt.Market.Name, &pt.PurchasedAt, &pt.Quantity, &unit, &pt.UnitPrice, &pt.TotalPrice}
	err := row.Scan(append(dest, extra...)...)
	pt.Unit = domain.Unit(unit)
	return pt, err
}

func (r *Receipts) Products(ctx context.Context, houseID, query string, limit int) ([]domain.ProductPrices, error) {
	// The latest line of each product at each market; products by when they were last bought.
	rows, err := r.DB.Query(ctx, `
		WITH latest AS (
			SELECT DISTINCT ON (i.name_key, p.market_id)
				i.name_key, i.name, i.category, i.icon,
				p.id AS purchase_id, m.id AS market_id, m.cnpj, m.name AS market_name, p.purchased_at,
				i.quantity, i.unit, i.unit_price, i.total_price
			FROM purchase_items i JOIN purchases p ON p.id = i.purchase_id JOIN markets m ON m.id = p.market_id
			WHERE i.house_id = $1 AND ($2 = '' OR strpos(i.name_key, lower($2)) > 0)
			ORDER BY i.name_key, p.market_id, p.purchased_at DESC, i.position
		), recency AS (
			SELECT name_key, max(purchased_at) AS last FROM latest GROUP BY name_key
		)
		SELECT l.name_key, l.name, l.category, l.icon, l.purchase_id, l.market_id, l.cnpj, l.market_name, l.purchased_at,
			l.quantity, l.unit, l.unit_price, l.total_price
		FROM latest l JOIN recency r USING (name_key)
		ORDER BY r.last DESC, l.name_key, l.unit_price NULLS LAST, l.total_price`, houseID, query)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.ProductPrices{}
	index := map[string]int{}
	for rows.Next() {
		var key, name, category, icon, unit string
		var pt domain.PricePoint
		if err := rows.Scan(&key, &name, &category, &icon, &pt.PurchaseID, &pt.Market.ID, &pt.Market.CNPJ, &pt.Market.Name,
			&pt.PurchasedAt, &pt.Quantity, &unit, &pt.UnitPrice, &pt.TotalPrice); err != nil {
			return nil, err
		}
		pt.Unit = domain.Unit(unit)
		i, ok := index[key]
		if !ok {
			if len(out) == limit {
				continue
			}
			i = len(out)
			index[key] = i
			out = append(out, domain.ProductPrices{Name: name, Category: domain.Category(category), Icon: icon})
		}
		out[i].Latest = append(out[i].Latest, pt)
	}
	return out, rows.Err()
}

func (r *Receipts) PriceHistory(ctx context.Context, houseID, name string) ([]domain.PricePoint, error) {
	rows, err := r.DB.Query(ctx, `SELECT `+pointColumns+`
		FROM purchase_items i JOIN purchases p ON p.id = i.purchase_id JOIN markets m ON m.id = p.market_id
		WHERE i.house_id = $1 AND i.name_key = lower($2) ORDER BY p.purchased_at DESC, i.position`, houseID, name)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []domain.PricePoint{}
	for rows.Next() {
		pt, err := scanPoint(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, pt)
	}
	return out, rows.Err()
}

func (r *Receipts) Spending(ctx context.Context, houseID string, from, to time.Time) (domain.Spending, error) {
	var s domain.Spending
	err := r.DB.QueryRow(ctx, `SELECT coalesce(sum(total), 0)::float8, count(*), count(DISTINCT market_id)
		FROM purchases WHERE house_id = $1 AND purchased_at >= $2 AND purchased_at < $3`, houseID, from, to).Scan(&s.Total, &s.Purchases, &s.Markets)
	return s, err
}

func (r *Receipts) GenericNames(ctx context.Context, gtins []string) (map[string]string, error) {
	rows, err := r.DB.Query(ctx, `SELECT DISTINCT ON (gtin) gtin, generic_name FROM (
			SELECT gtin, generic_name, count(*) AS n FROM purchase_items
			WHERE gtin = ANY($1) AND generic_name <> '' GROUP BY gtin, generic_name) g
		ORDER BY gtin, n DESC, generic_name`, gtins)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := map[string]string{}
	for rows.Next() {
		var g, name string
		if err := rows.Scan(&g, &name); err != nil {
			return nil, err
		}
		out[g] = name
	}
	return out, rows.Err()
}
