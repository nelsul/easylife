package domain

import (
	"regexp"
	"sort"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"
)

// PriceWindow is how far back purchases count in the price base.
const PriceWindow = 90 * 24 * time.Hour

// PoolMinHouses is how many other houses must have bought a product at a market before their
// prices count for a house: an average of one other house would be that house's price.
const PoolMinHouses = 2

// GenericNameMax is the longest generic product name kept.
const GenericNameMax = 80

// CleanGTIN answers the barcode as 14 digits, or "" when s isn't a valid GTIN-8, -12, -13 or
// -14 (wrong length or check digit), or is a shop's own code (prefix 2, for weighed items).
func CleanGTIN(s string) string {
	s = strings.TrimSpace(s)
	switch len(s) {
	case 8, 12, 13, 14:
	default:
		return ""
	}
	for _, r := range s {
		if r < '0' || r > '9' {
			return ""
		}
	}
	s = strings.Repeat("0", 14-len(s)) + s
	sum := 0
	for i := 0; i < 13; i++ {
		d := int(s[i] - '0')
		if i%2 == 0 {
			d *= 3
		}
		sum += d
	}
	if (10-sum%10)%10 != int(s[13]-'0') || strings.Trim(s, "0") == "" {
		return ""
	}
	if trimmed := strings.TrimLeft(s, "0"); len(s) == 14 && len(trimmed) == 13 && trimmed[0] == '2' {
		return "" // in-store code (weighed or shop-made items), not a product
	}
	return s
}

// CleanGenericName tidies the AI's generic name; "" when there is none.
func CleanGenericName(s string) string {
	s = tidy(s)
	if utf8.RuneCountInString(s) > GenericNameMax {
		s = string([]rune(s)[:GenericNameMax])
	}
	return s
}

// PriceKey groups a product's prices across houses: its generic name, ignoring case, accents and
// plural s. Without one, the line's own name, kept to its house.
func PriceKey(houseID, genericName, name string) string {
	if k := matchKey(genericName); k != "" {
		return "name:" + k
	}
	return "house:" + houseID + ":" + strings.ToLower(name)
}

// PriceStat is what the price base knows of a product at a market, in one unit, split between
// the house asking and the others.
type PriceStat struct {
	PriceKey    string
	Market      Market
	Unit        Unit
	OwnSum      float64
	OwnN        int
	OtherSum    float64
	OtherN      int
	OtherHouses int
}

// Average is the price the house may see: everyone's when enough other houses bought it, else
// only its own; ok is false when there's neither.
func (s PriceStat) Average() (avg float64, samples int, ok bool) {
	if s.OtherHouses >= PoolMinHouses {
		n := s.OwnN + s.OtherN
		return (s.OwnSum + s.OtherSum) / float64(n), n, true
	}
	if s.OwnN > 0 {
		return s.OwnSum / float64(s.OwnN), s.OwnN, true
	}
	return 0, 0, false
}

// MarketPrice is a product's average price at a market.
type MarketPrice struct {
	Market  Market
	Unit    Unit
	Price   float64
	Samples int
}

// ListLine is an item on the shopping list, with the product the price base knows it as.
type ListLine struct {
	ItemID   string
	Quantity *float64
	Unit     Unit
	PriceKey string
	Product  string
}

// ItemPrices is where a list item costs what: cheapest market first, with the estimated cost
// of the amount on the list there.
type ItemPrices struct {
	ItemID  string
	Product string
	Markets []MarketPrice
	// Cost is the estimated cost at the cheapest market.
	Cost float64
}

// MarketTotal is what the list would cost at one market, for the items it has prices for.
type MarketTotal struct {
	Market  Market
	Total   float64
	Covered int
}

// Recommendation is the list priced: each item, each market's total, and the estimate when
// every item is bought where it's cheapest.
type Recommendation struct {
	Items    []ItemPrices
	Markets  []MarketTotal
	Estimate float64
	Covered  int
	Of       int
}

// cost is what the list's amount costs at price p: times the quantity when the units agree
// (both by unit, or the same measure); a measure on the list over the product's package size
// ("2 l" of "Leite integral 1 L" is two); else one.
func cost(l ListLine, p MarketPrice) float64 {
	if l.Quantity == nil || *l.Quantity <= 0 {
		return p.Price
	}
	byUnit := func(u Unit) bool { return u == "" || u == "un" }
	if l.Unit == p.Unit || (byUnit(l.Unit) && byUnit(p.Unit)) {
		return p.Price * *l.Quantity
	}
	if size, unit, ok := PackageSize(l.Product); ok && byUnit(p.Unit) {
		if want, ok := inBase(*l.Quantity, l.Unit); ok {
			if have, ok := inBase(size, unit); ok && sameDimension(l.Unit, unit) && have > 0 {
				return p.Price * want / have
			}
		}
	}
	return p.Price
}

var sizeRE = regexp.MustCompile(`(?i)(\d+(?:[.,]\d+)?)\s*(kg|g|l|ml)\b`)

// PackageSize reads the size at the end of a generic name: "Arroz branco 5 kg" is 5 kg.
func PackageSize(name string) (float64, Unit, bool) {
	m := sizeRE.FindAllStringSubmatch(name, -1)
	if len(m) == 0 {
		return 0, "", false
	}
	last := m[len(m)-1]
	n, err := strconv.ParseFloat(strings.ReplaceAll(last[1], ",", "."), 64)
	return n, Unit(strings.ToLower(last[2])), err == nil
}

// inBase is an amount in grams or millilitres.
func inBase(n float64, u Unit) (float64, bool) {
	switch u {
	case "kg", "l":
		return n * 1000, true
	case "g", "ml":
		return n, true
	}
	return 0, false
}

func sameDimension(a, b Unit) bool {
	weight := func(u Unit) bool { return u == "kg" || u == "g" }
	volume := func(u Unit) bool { return u == "l" || u == "ml" }
	return (weight(a) && weight(b)) || (volume(a) && volume(b))
}

// UnitFits tells whether a product's package is measured like the list's unit (a litre on the
// list fits "Leite integral 1 L" better than "Leite condensado 395 g").
func UnitFits(product string, u Unit) bool {
	_, unit, ok := PackageSize(product)
	return ok && sameDimension(unit, u)
}

// Recommend prices the list from the averages each item's product has, by market. A product's
// prices are compared in the unit most of its samples use.
func Recommend(lines []ListLine, stats map[string][]PriceStat) Recommendation {
	rec := Recommendation{Of: len(lines)}
	totals := map[string]*MarketTotal{}
	var order []string
	for _, l := range lines {
		var prices []MarketPrice
		byUnit := map[Unit]int{}
		for _, s := range stats[l.PriceKey] {
			if avg, n, ok := s.Average(); ok {
				prices = append(prices, MarketPrice{s.Market, s.Unit, avg, n})
				byUnit[s.Unit] += n
			}
		}
		var unit Unit
		best := -1
		for u, n := range byUnit {
			if n > best || (n == best && u < unit) {
				unit, best = u, n
			}
		}
		kept := prices[:0]
		for _, p := range prices {
			if p.Unit == unit {
				kept = append(kept, p)
			}
		}
		if len(kept) == 0 {
			continue
		}
		sort.SliceStable(kept, func(i, j int) bool {
			if kept[i].Price != kept[j].Price {
				return kept[i].Price < kept[j].Price
			}
			return kept[i].Market.Name < kept[j].Market.Name
		})
		it := ItemPrices{ItemID: l.ItemID, Product: l.Product, Markets: kept, Cost: cost(l, kept[0])}
		rec.Items = append(rec.Items, it)
		rec.Estimate += it.Cost
		rec.Covered++
		for _, p := range kept {
			t := totals[p.Market.ID]
			if t == nil {
				t = &MarketTotal{Market: p.Market}
				totals[p.Market.ID] = t
				order = append(order, p.Market.ID)
			}
			t.Total += cost(l, p)
			t.Covered++
		}
	}
	for _, id := range order {
		rec.Markets = append(rec.Markets, *totals[id])
	}
	// The best single market covers the most items, then costs least.
	sort.SliceStable(rec.Markets, func(i, j int) bool {
		a, b := rec.Markets[i], rec.Markets[j]
		if a.Covered != b.Covered {
			return a.Covered > b.Covered
		}
		return a.Total < b.Total
	})
	return rec
}

// FitsProduct scores how well a product the price base knows fits a name on the list: -1 when
// it doesn't (the list's words must all be in the product's name), else how many words the
// product adds (fewer fits better: "Leite" is "Leite integral 1 L" before "Leite condensado
// em pó 395 g").
func FitsProduct(product, wanted string) int {
	p, w := matchKey(product), matchKey(wanted)
	if w == "" || !containsAllWords(p, w) {
		return -1
	}
	return len(strings.Fields(p)) - len(strings.Fields(w))
}

func containsAllWords(whole, part string) bool {
	words := map[string]bool{}
	for _, x := range strings.Fields(whole) {
		words[x] = true
	}
	for _, x := range strings.Fields(part) {
		if !words[x] {
			return false
		}
	}
	return true
}
