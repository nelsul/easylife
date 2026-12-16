package httpapi

import (
	"testing"

	"github.com/nelsul/easylife/api/internal/domain"
)

func TestStockFromPhoto(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	base := newHouse(t, ts)
	ana, carla := ts.as("ana"), ts.as("carla")

	var butter stockJSON
	ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Manteiga", Category: "dairy_eggs"}}, &butter)

	six := 6.0
	ts.reader.seen = []domain.StockSuggestion{
		{ItemFields: domain.ItemFields{Name: "Ovos", Category: domain.CategoryDairy, Icon: "icon:eggs", Quantity: &six, Unit: "un"}, Location: domain.LocationFridge},
		{ItemFields: domain.ItemFields{Name: "manteiga", Category: domain.CategoryDairy}, Location: domain.LocationFridge},
		{ItemFields: domain.ItemFields{Name: "Ovos", Category: domain.CategoryDairy}},      // seen twice
		{ItemFields: domain.ItemFields{Name: "Ketchup", Category: "sauces", Unit: "tube"}}, // the AI made up a category and unit
		{ItemFields: domain.ItemFields{Name: "  "}},                                        // no name: dropped
	}
	type suggestion struct {
		itemFieldsJSON
		LocationID *string `json:"location_id"`
		InStockID  *string `json:"in_stock_id"`
	}
	var got struct{ Items []suggestion }
	if code := postJPEG(t, ana, base+"/stock/photo", &got); code != 200 || len(got.Items) != 3 {
		t.Fatalf("suggestions: %d %+v", code, got)
	}
	var locs struct{ Locations []locationJSON }
	ana.do("GET", base+"/locations", nil, &locs)
	eggs, butterSeen, ketchup := got.Items[0], got.Items[1], got.Items[2]
	if eggs.LocationID == nil || *eggs.LocationID != locs.Locations[0].ID || eggs.InStockID != nil || *eggs.Quantity != 6 {
		t.Fatalf("eggs in the fridge, new: %+v", eggs)
	}
	if butterSeen.InStockID == nil || *butterSeen.InStockID != butter.ID {
		t.Fatalf("butter already in stock: %+v", butterSeen)
	}
	if ketchup.Category != "other" || ketchup.Unit != "" || ketchup.LocationID != nil {
		t.Fatalf("ketchup tidied: %+v", ketchup)
	}
	if len(ts.reader.hints.KnownNames) != 1 || ts.reader.hints.KnownNames[0] != "Manteiga" {
		t.Fatalf("hints: %+v", ts.reader.hints)
	}
	if code := postJPEG(t, carla, base+"/stock/photo", nil); code != 404 {
		t.Fatalf("outsider: %d", code)
	}

	// The person adds the eggs and the ketchup; nothing was added before.
	var stock stockOut
	if ana.do("GET", base+"/stock", nil, &stock); len(stock.Items) != 1 {
		t.Fatalf("nothing added by reading: %+v", stock)
	}
	var added struct{ Items []stockJSON }
	in := map[string]any{"items": []stockInput{
		{itemFieldsJSON: eggs.itemFieldsJSON, LocationID: eggs.LocationID},
		{itemFieldsJSON: ketchup.itemFieldsJSON},
	}}
	if code := ana.do("POST", base+"/stock/batch", in, &added); code != 201 || len(added.Items) != 2 {
		t.Fatalf("batch: %d %+v", code, added)
	}
	if ana.do("GET", base+"/stock", nil, &stock); len(stock.Items) != 3 || stock.find("Ovos").LocationID == nil {
		t.Fatalf("stock after adding: %+v", stock)
	}

	var e errOut
	if code := ana.do("POST", base+"/stock/batch", map[string]any{"items": []stockInput{{itemFieldsJSON: itemFieldsJSON{Name: "x", Unit: "ton"}}}}, &e); code != 400 || e.Code != "bad_item" {
		t.Fatalf("bad item in a batch: %d %+v", code, e)
	}
	ts.reader.seen = nil
	if code := postJPEG(t, ana, base+"/stock/photo", &e); code != 422 || e.Code != "nothing_seen" {
		t.Fatalf("nothing seen: %d %+v", code, e)
	}
}
