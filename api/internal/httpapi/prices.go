package httpapi

import (
	"net/http"

	"github.com/go-chi/chi/v5"
)

// GET /houses/{id}/list/prices: where each list item is cheapest, each market's total and the
// estimate (api/API.md, "The price base").
func (s *Server) handleListPrices(w http.ResponseWriter, r *http.Request) {
	rec, err := s.Prices.ForList(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type priceJSON struct {
		Market  marketJSON `json:"market"`
		Price   float64    `json:"price"`
		Unit    string     `json:"unit"`
		Samples int        `json:"samples"`
	}
	type itemJSON struct {
		ItemID  string      `json:"item_id"`
		Product string      `json:"product"`
		Cost    float64     `json:"cost"`
		Markets []priceJSON `json:"markets"`
	}
	type totalJSON struct {
		Market  marketJSON `json:"market"`
		Total   float64    `json:"total"`
		Covered int        `json:"covered"`
	}
	out := struct {
		Estimate float64     `json:"estimate"`
		Covered  int         `json:"covered"`
		Of       int         `json:"of"`
		Items    []itemJSON  `json:"items"`
		Markets  []totalJSON `json:"markets"`
	}{Estimate: round2(rec.Estimate), Covered: rec.Covered, Of: rec.Of, Items: []itemJSON{}, Markets: []totalJSON{}}
	for _, it := range rec.Items {
		ij := itemJSON{ItemID: it.ItemID, Product: it.Product, Cost: round2(it.Cost), Markets: []priceJSON{}}
		for _, m := range it.Markets {
			ij.Markets = append(ij.Markets, priceJSON{marketJSON{m.Market.ID, m.Market.CNPJ, m.Market.Name}, round2(m.Price), string(m.Unit), m.Samples})
		}
		out.Items = append(out.Items, ij)
	}
	for _, m := range rec.Markets {
		out.Markets = append(out.Markets, totalJSON{marketJSON{m.Market.ID, m.Market.CNPJ, m.Market.Name}, round2(m.Total), m.Covered})
	}
	writeJSON(w, 200, out)
}

func round2(x float64) float64 {
	if x < 0 {
		return -round2(-x)
	}
	return float64(int64(x*100+0.5)) / 100
}
