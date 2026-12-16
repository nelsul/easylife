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

type locationJSON struct {
	ID   string `json:"id"`
	Kind string `json:"kind"`
	Name string `json:"name"`
}

// itemFieldsJSON are the fields stock and list items share, as the apps send and read them.
type itemFieldsJSON struct {
	Name     string   `json:"name"`
	Category string   `json:"category"`
	Icon     string   `json:"icon"`
	Quantity *float64 `json:"quantity"`
	Unit     string   `json:"unit"`
}

func (f itemFieldsJSON) domain() domain.ItemFields {
	return domain.ItemFields{Name: f.Name, Category: domain.Category(f.Category), Icon: f.Icon, Quantity: f.Quantity, Unit: domain.Unit(f.Unit)}
}

func fieldsJSON(f domain.ItemFields) itemFieldsJSON {
	return itemFieldsJSON{Name: f.Name, Category: string(f.Category), Icon: f.Icon, Quantity: f.Quantity, Unit: string(f.Unit)}
}

type stockInput struct {
	itemFieldsJSON
	LocationID  *string  `json:"location_id"`
	ExpiresOn   *string  `json:"expires_on"` // YYYY-MM-DD
	MinQuantity *float64 `json:"min_quantity"`
	MarkedLow   bool     `json:"marked_low"`
}

func (in stockInput) domain(id string) (domain.StockItem, error) {
	it := domain.StockItem{ID: id, ItemFields: in.itemFieldsJSON.domain(), MinQuantity: in.MinQuantity, MarkedLow: in.MarkedLow}
	if in.LocationID != nil {
		it.LocationID = *in.LocationID
	}
	if in.ExpiresOn != nil && *in.ExpiresOn != "" {
		d, err := time.Parse(time.DateOnly, *in.ExpiresOn)
		if err != nil {
			return it, domain.ErrBadItem
		}
		it.ExpiresOn = &d
	}
	return it, nil
}

type stockJSON struct {
	ID string `json:"id"`
	itemFieldsJSON
	LocationID  *string   `json:"location_id"`
	ExpiresOn   *string   `json:"expires_on"`
	MinQuantity *float64  `json:"min_quantity"`
	MarkedLow   bool      `json:"marked_low"`
	Low         bool      `json:"low"`
	Expiring    bool      `json:"expiring"`
	Expired     bool      `json:"expired"`
	UpdatedAt   time.Time `json:"updated_at"`
}

func stockItem(it domain.StockItem, today time.Time, expiringDays int) stockJSON {
	out := stockJSON{ID: it.ID, itemFieldsJSON: fieldsJSON(it.ItemFields), MinQuantity: it.MinQuantity, MarkedLow: it.MarkedLow,
		Low: it.Low(), Expiring: it.Expiring(today, expiringDays), Expired: it.Expiring(today, -1), UpdatedAt: it.UpdatedAt}
	if it.LocationID != "" {
		out.LocationID = &it.LocationID
	}
	if it.ExpiresOn != nil {
		d := it.ExpiresOn.Format(time.DateOnly)
		out.ExpiresOn = &d
	}
	return out
}

type listInput struct {
	itemFieldsJSON
	StockItemID *string `json:"stock_item_id"`
}

func (in listInput) domain(id string) domain.ListItem {
	it := domain.ListItem{ID: id, ItemFields: in.itemFieldsJSON.domain()}
	if in.StockItemID != nil {
		it.StockItemID = *in.StockItemID
	}
	return it
}

type listJSON struct {
	ID string `json:"id"`
	itemFieldsJSON
	InCart      bool       `json:"in_cart"`
	StockItemID *string    `json:"stock_item_id"`
	AddedBy     personJSON `json:"added_by"`
	CreatedAt   time.Time  `json:"created_at"`
}

func listItem(it domain.ListItem) listJSON {
	out := listJSON{ID: it.ID, itemFieldsJSON: fieldsJSON(it.ItemFields), InCart: it.InCart, AddedBy: person(it.AddedBy), CreatedAt: it.CreatedAt}
	if it.StockItemID != "" {
		out.StockItemID = &it.StockItemID
	}
	return out
}

// Places

func (s *Server) handleLocations(w http.ResponseWriter, r *http.Request) {
	list, err := s.Stock.Locations(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]locationJSON, 0, len(list))
	for _, l := range list {
		out = append(out, locationJSON{ID: l.ID, Kind: string(l.Kind), Name: l.Name})
	}
	writeJSON(w, 200, map[string]any{"locations": out})
}

type locationInput struct {
	Name string `json:"name"`
}

func (s *Server) handleAddLocation(w http.ResponseWriter, r *http.Request) {
	var in locationInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	l, err := s.Stock.AddLocation(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), in.Name)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, locationJSON{ID: l.ID, Kind: string(l.Kind), Name: l.Name})
}

func (s *Server) handleRenameLocation(w http.ResponseWriter, r *http.Request) {
	var in locationInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	s.noContent(w, r, s.Stock.RenameLocation(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "locationId"), in.Name))
}

func (s *Server) handleDeleteLocation(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Stock.DeleteLocation(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "locationId")))
}

// Stock

func (s *Server) writeStock(w http.ResponseWriter, r *http.Request, status int, it domain.StockItem) {
	// The flags depend on the house's warning; reading it again keeps one place for the rule.
	view, err := s.Stock.Stock(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, status, stockItem(it, view.Today, view.ExpiringDays))
}

func (s *Server) handleStock(w http.ResponseWriter, r *http.Request) {
	view, err := s.Stock.Stock(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]stockJSON, 0, len(view.Items))
	for _, it := range view.Items {
		out = append(out, stockItem(it, view.Today, view.ExpiringDays))
	}
	writeJSON(w, 200, map[string]any{"items": out, "expiring_days": view.ExpiringDays})
}

func (s *Server) handleAddStock(w http.ResponseWriter, r *http.Request) {
	var in stockInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	it, err := in.domain("")
	if err == nil {
		it, err = s.Stock.AddStock(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), it)
	}
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	s.writeStock(w, r, 201, it)
}

func (s *Server) handleUpdateStock(w http.ResponseWriter, r *http.Request) {
	var in stockInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	it, err := in.domain(chi.URLParam(r, "itemId"))
	if err == nil {
		it, err = s.Stock.UpdateStock(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), it)
	}
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	s.writeStock(w, r, 200, it)
}

func (s *Server) handleMarkLow(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Low bool `json:"low"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	it, err := s.Stock.MarkLow(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "itemId"), in.Low)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	s.writeStock(w, r, 200, it)
}

func (s *Server) handleDeleteStock(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Stock.DeleteStock(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "itemId")))
}

func (s *Server) handleStockToList(w http.ResponseWriter, r *http.Request) {
	it, err := s.Stock.StockToList(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "itemId"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, listItem(it))
}

// The shopping list

func (s *Server) handleList(w http.ResponseWriter, r *http.Request) {
	list, err := s.Stock.List(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]listJSON, 0, len(list))
	for _, it := range list {
		out = append(out, listItem(it))
	}
	writeJSON(w, 200, map[string]any{"items": out})
}

func (s *Server) handleAddToList(w http.ResponseWriter, r *http.Request) {
	var in listInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	it, err := s.Stock.AddToList(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), in.domain(""))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, listItem(it))
}

func (s *Server) handleUpdateListItem(w http.ResponseWriter, r *http.Request) {
	var in listInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	it, err := s.Stock.UpdateListItem(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), in.domain(chi.URLParam(r, "itemId")))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, listItem(it))
}

func (s *Server) handleSetInCart(w http.ResponseWriter, r *http.Request) {
	var in struct {
		InCart bool `json:"in_cart"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	s.noContent(w, r, s.Stock.SetInCart(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "itemId"), in.InCart))
}

func (s *Server) handleDeleteListItem(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Stock.DeleteListItem(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "itemId")))
}

func (s *Server) handleFinishShopping(w http.ResponseWriter, r *http.Request) {
	var in struct {
		ToStock bool `json:"to_stock"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	n, err := s.Stock.FinishShopping(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), in.ToStock)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]int{"finished": n})
}

// Photos

func (s *Server) handleAddPhoto(w http.ResponseWriter, r *http.Request) {
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, usecase.PhotoMax+1))
	if err != nil {
		s.writeError(w, r, domain.ErrBadPhoto)
		return
	}
	id, err := s.Stock.AddPhoto(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), data)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, map[string]string{"id": id, "icon": "photo:" + id})
}

// handlePhoto sends the app to a short-lived link to the picture.
func (s *Server) handlePhoto(w http.ResponseWriter, r *http.Request) {
	u, err := s.Stock.PhotoURL(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "photoId"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	w.Header().Set("Cache-Control", "private, max-age=600")
	http.Redirect(w, r, u, http.StatusFound)
}

// Adding from a photo

func (s *Server) handleStockPhoto(w http.ResponseWriter, r *http.Request) {
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, domain.ReceiptPhotoMax+1))
	if err != nil {
		s.writeError(w, r, domain.ErrBadReceiptPhoto)
		return
	}
	list, err := s.Stock.SuggestFromPhoto(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), data)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type suggestionJSON struct {
		itemFieldsJSON
		LocationID *string `json:"location_id"`
		InStockID  *string `json:"in_stock_id"`
	}
	out := make([]suggestionJSON, 0, len(list))
	for _, sg := range list {
		sj := suggestionJSON{itemFieldsJSON: fieldsJSON(sg.Item.ItemFields)}
		if sg.Item.LocationID != "" {
			sj.LocationID = &sg.Item.LocationID
		}
		if sg.InStock != nil {
			sj.InStockID = &sg.InStock.ID
		}
		out = append(out, sj)
	}
	writeJSON(w, 200, map[string]any{"items": out})
}

func (s *Server) handleAddManyStock(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Items []stockInput `json:"items"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	items := make([]domain.StockItem, 0, len(in.Items))
	for _, it := range in.Items {
		item, err := it.domain("")
		if err != nil {
			s.writeError(w, r, err)
			return
		}
		items = append(items, item)
	}
	added, err := s.Stock.AddMany(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), items)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	view, err := s.Stock.Stock(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]stockJSON, 0, len(added))
	for _, it := range added {
		out = append(out, stockItem(it, view.Today, view.ExpiringDays))
	}
	writeJSON(w, 201, map[string]any{"items": out})
}
