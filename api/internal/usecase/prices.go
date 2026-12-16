package usecase

import (
	"context"
	"strings"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// ProductRef is a product of the price base: its key, the name it shows as, and how many
// purchase lines it has.
type ProductRef struct {
	Key     string
	Name    string
	Samples int
}

// PriceRepository reads the price base: every house's purchase lines, by product and market.
type PriceRepository interface {
	// HouseProducts maps names the house bought (lower case) to the product of their latest
	// purchase.
	HouseProducts(ctx context.Context, houseID string, nameKeys []string) (map[string]ProductRef, error)
	// Products is the generic products bought since, at shops known by CNPJ or by the house.
	Products(ctx context.Context, houseID string, since time.Time) ([]ProductRef, error)
	// PriceStats is what each product cost at each market since, split between the house and
	// the others (domain.PriceStat).
	PriceStats(ctx context.Context, houseID string, keys []string, since time.Time) ([]domain.PriceStat, error)
}

// Prices prices the shopping list from the price base.
type Prices struct {
	Houses HouseRepository
	Stock  StockRepository
	Repo   PriceRepository
	Now    func() time.Time
}

func (p *Prices) now() time.Time {
	if p.Now != nil {
		return p.Now()
	}
	return time.Now()
}

// ForList says, for the house's shopping list, where each item is cheapest and its estimated
// cost, what the list costs at each market, and the estimate buying each where it's cheapest.
// An item is the product the house last bought under its name; else the generic product its
// name fits best.
func (p *Prices) ForList(ctx context.Context, userID, houseID string) (domain.Recommendation, error) {
	if _, err := p.Houses.GetForUser(ctx, houseID, userID); err != nil {
		return domain.Recommendation{}, err
	}
	items, err := p.Stock.List(ctx, houseID)
	if err != nil {
		return domain.Recommendation{}, err
	}
	names := make([]string, len(items))
	for i, it := range items {
		names[i] = strings.ToLower(it.Name)
	}
	bought, err := p.Repo.HouseProducts(ctx, houseID, names)
	if err != nil {
		return domain.Recommendation{}, err
	}
	since := p.now().Add(-domain.PriceWindow)
	var products []ProductRef
	loaded := false
	lines := make([]domain.ListLine, 0, len(items))
	var keys []string
	seen := map[string]bool{}
	for i, it := range items {
		ref, ok := bought[names[i]]
		if !ok {
			if !loaded {
				if products, err = p.Repo.Products(ctx, houseID, since); err != nil {
					return domain.Recommendation{}, err
				}
				loaded = true
			}
			ref, ok = bestFit(products, it.Name, it.Unit)
		}
		line := domain.ListLine{ItemID: it.ID, Quantity: it.Quantity, Unit: it.Unit}
		if ok {
			line.PriceKey, line.Product = ref.Key, ref.Name
			if !seen[ref.Key] {
				seen[ref.Key] = true
				keys = append(keys, ref.Key)
			}
		}
		lines = append(lines, line)
	}
	stats := map[string][]domain.PriceStat{}
	if len(keys) > 0 {
		list, err := p.Repo.PriceStats(ctx, houseID, keys, since)
		if err != nil {
			return domain.Recommendation{}, err
		}
		for _, s := range list {
			stats[s.PriceKey] = append(stats[s.PriceKey], s)
		}
	}
	return domain.Recommend(lines, stats), nil
}

// bestFit is the product whose name fits the wanted name with the fewest extra words (one fewer
// when its package is measured like the list's unit), then the most bought.
func bestFit(products []ProductRef, wanted string, unit domain.Unit) (ProductRef, bool) {
	var best ProductRef
	bestScore := -1
	for _, pr := range products {
		s := domain.FitsProduct(pr.Name, wanted)
		if s < 0 {
			continue
		}
		if s > 0 && domain.UnitFits(pr.Name, unit) {
			s--
		}
		if bestScore < 0 || s < bestScore || (s == bestScore && pr.Samples > best.Samples) {
			best, bestScore = pr, s
		}
	}
	return best, bestScore >= 0
}
