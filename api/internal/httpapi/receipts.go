package httpapi

import (
	"io"
	"net/http"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// Shapes

type marketJSON struct {
	ID   string `json:"id,omitempty"`
	CNPJ string `json:"cnpj"`
	Name string `json:"name"`
}

type receiptLineJSON struct {
	RawName string `json:"raw_name"`
	itemFieldsJSON
	UnitPrice  *float64 `json:"unit_price"`
	TotalPrice float64  `json:"total_price"`
	ToStock    bool     `json:"to_stock"`
}

func receiptLine(l domain.ReceiptLine) receiptLineJSON {
	return receiptLineJSON{RawName: l.RawName, itemFieldsJSON: fieldsJSON(l.ItemFields), UnitPrice: l.UnitPrice, TotalPrice: l.TotalPrice, ToStock: l.ToStock}
}

func (l receiptLineJSON) domain() domain.ReceiptLine {
	return domain.ReceiptLine{RawName: l.RawName, ItemFields: l.itemFieldsJSON.domain(), UnitPrice: l.UnitPrice, TotalPrice: l.TotalPrice, ToStock: l.ToStock}
}

type draftJSON struct {
	ID          string            `json:"id"`
	Source      string            `json:"source"`
	Market      marketJSON        `json:"market"`
	PurchasedAt *time.Time        `json:"purchased_at"`
	Total       *float64          `json:"total"`
	HasAccess   bool              `json:"has_access_key"`
	HasPhoto    bool              `json:"has_photo"`
	Lines       []receiptLineJSON `json:"lines"`
	CreatedBy   personJSON        `json:"created_by"`
	CreatedAt   time.Time         `json:"created_at"`
}

func draft(d domain.ReceiptDraft) draftJSON {
	out := draftJSON{ID: d.ID, Source: string(d.Source), Market: marketJSON{CNPJ: d.MarketCNPJ, Name: d.MarketName},
		PurchasedAt: d.PurchasedAt, Total: d.Total, HasAccess: d.AccessKey != "", HasPhoto: d.HasPhoto,
		CreatedBy: person(d.CreatedBy), CreatedAt: d.CreatedAt, Lines: []receiptLineJSON{}}
	for _, l := range d.Lines {
		out.Lines = append(out.Lines, receiptLine(l))
	}
	return out
}

type purchaseJSON struct {
	ID          string     `json:"id"`
	Source      string     `json:"source"`
	Market      marketJSON `json:"market"`
	PurchasedAt time.Time  `json:"purchased_at"`
	Total       float64    `json:"total"`
	ItemCount   int        `json:"item_count"`
	CreatedBy   personJSON `json:"created_by"`
}

func purchase(p domain.Purchase) purchaseJSON {
	return purchaseJSON{ID: p.ID, Source: string(p.Source), Market: marketJSON{ID: p.Market.ID, CNPJ: p.Market.CNPJ, Name: p.Market.Name},
		PurchasedAt: p.PurchasedAt, Total: p.Total, ItemCount: p.ItemCount, CreatedBy: person(p.CreatedBy)}
}

type priceJSON struct {
	PurchaseID  string     `json:"purchase_id"`
	Market      marketJSON `json:"market"`
	PurchasedAt time.Time  `json:"purchased_at"`
	Quantity    *float64   `json:"quantity"`
	Unit        string     `json:"unit"`
	UnitPrice   *float64   `json:"unit_price"`
	TotalPrice  float64    `json:"total_price"`
}

func price(p domain.PricePoint) priceJSON {
	return priceJSON{PurchaseID: p.PurchaseID, Market: marketJSON{ID: p.Market.ID, CNPJ: p.Market.CNPJ, Name: p.Market.Name},
		PurchasedAt: p.PurchasedAt, Quantity: p.Quantity, Unit: string(p.Unit), UnitPrice: p.UnitPrice, TotalPrice: p.TotalPrice}
}

// Reading receipts

func (s *Server) handleReadReceiptPhoto(w http.ResponseWriter, r *http.Request) {
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, domain.ReceiptPhotoMax+1))
	if err != nil {
		s.writeError(w, r, domain.ErrBadReceiptPhoto)
		return
	}
	d, err := s.Receipts.ReadPhoto(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), data)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, draft(d))
}

func (s *Server) handleReadNFCe(w http.ResponseWriter, r *http.Request) {
	var in struct {
		URL string `json:"url"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	d, err := s.Receipts.ReadNFCe(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), in.URL)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, draft(d))
}

func (s *Server) handleDrafts(w http.ResponseWriter, r *http.Request) {
	list, err := s.Receipts.Drafts(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]draftJSON, 0, len(list))
	for _, d := range list {
		out = append(out, draft(d))
	}
	writeJSON(w, 200, map[string]any{"drafts": out})
}

func (s *Server) handleDraft(w http.ResponseWriter, r *http.Request) {
	d, err := s.Receipts.Draft(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "draftId"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, draft(d))
}

func (s *Server) handleDraftPhoto(w http.ResponseWriter, r *http.Request) {
	u, err := s.Receipts.DraftPhotoURL(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "draftId"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	w.Header().Set("Cache-Control", "private, no-store")
	http.Redirect(w, r, u, http.StatusFound)
}

func (s *Server) handleDiscardDraft(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Receipts.Discard(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "draftId")))
}

func (s *Server) handleConfirmDraft(w http.ResponseWriter, r *http.Request) {
	var in struct {
		MarketName  string            `json:"market_name"`
		PurchasedAt *time.Time        `json:"purchased_at"`
		Lines       []receiptLineJSON `json:"lines"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	review := usecase.Review{MarketName: in.MarketName, PurchasedAt: in.PurchasedAt}
	for _, l := range in.Lines {
		review.Lines = append(review.Lines, l.domain())
	}
	p, err := s.Receipts.Confirm(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "draftId"), review)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, purchase(p))
}

// Purchases, prices and spending

func (s *Server) handlePurchases(w http.ResponseWriter, r *http.Request) {
	list, err := s.Receipts.Purchases(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]purchaseJSON, 0, len(list))
	for _, p := range list {
		out = append(out, purchase(p))
	}
	writeJSON(w, 200, map[string]any{"purchases": out})
}

func (s *Server) handlePurchase(w http.ResponseWriter, r *http.Request) {
	p, items, err := s.Receipts.Purchase(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "purchaseId"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type itemJSON struct {
		RawName string `json:"raw_name"`
		itemFieldsJSON
		UnitPrice  *float64 `json:"unit_price"`
		TotalPrice float64  `json:"total_price"`
	}
	out := make([]itemJSON, 0, len(items))
	for _, it := range items {
		out = append(out, itemJSON{RawName: it.RawName, itemFieldsJSON: fieldsJSON(it.ItemFields), UnitPrice: it.UnitPrice, TotalPrice: it.TotalPrice})
	}
	writeJSON(w, 200, map[string]any{"purchase": purchase(p), "items": out})
}

func (s *Server) handleProducts(w http.ResponseWriter, r *http.Request) {
	list, err := s.Receipts.Products(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), r.URL.Query().Get("q"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type productJSON struct {
		Name     string      `json:"name"`
		Category string      `json:"category"`
		Icon     string      `json:"icon"`
		Markets  []priceJSON `json:"markets"`
	}
	out := make([]productJSON, 0, len(list))
	for _, p := range list {
		pj := productJSON{Name: p.Name, Category: string(p.Category), Icon: p.Icon, Markets: []priceJSON{}}
		for _, pt := range p.Latest {
			pj.Markets = append(pj.Markets, price(pt))
		}
		out = append(out, pj)
	}
	writeJSON(w, 200, map[string]any{"products": out})
}

func (s *Server) handlePriceHistory(w http.ResponseWriter, r *http.Request) {
	name := r.URL.Query().Get("name")
	points, err := s.Receipts.PriceHistory(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), name)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]priceJSON, 0, len(points))
	for _, p := range points {
		out = append(out, price(p))
	}
	writeJSON(w, 200, map[string]any{"name": name, "prices": out})
}

// handleSpending answers what the house spent in ?month=YYYY-MM (this month by default), in the
// server's time zone.
func (s *Server) handleSpending(w http.ResponseWriter, r *http.Request) {
	month := time.Now()
	if m := r.URL.Query().Get("month"); m != "" {
		t, err := time.ParseInLocation("2006-01", m, time.Local)
		if err != nil {
			s.writeError(w, r, errBadRequest)
			return
		}
		month = t
	}
	sp, err := s.Receipts.Spending(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), month)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]any{"month": month.Format("2006-01"), "total": sp.Total, "purchases": sp.Purchases, "markets": sp.Markets})
}
