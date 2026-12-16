package httpapi

import (
	"bufio"
	"bytes"
	"context"
	"net/http"
	"strings"
	"testing"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

type stockOut struct {
	Items        []stockJSON
	ExpiringDays int `json:"expiring_days"`
}

func (o stockOut) find(name string) *stockJSON {
	for i := range o.Items {
		if o.Items[i].Name == name {
			return &o.Items[i]
		}
	}
	return nil
}

type listOut struct{ Items []listJSON }

func (o listOut) find(name string) *listJSON {
	for i := range o.Items {
		if o.Items[i].Name == name {
			return &o.Items[i]
		}
	}
	return nil
}

func f(v float64) *float64 { return &v }
func s(v string) *string   { return &v }

// newHouse makes a house owned by ana with bruno in it, and answers its API path.
func newHouse(t *testing.T, ts *testServer) string {
	t.Helper()
	ana, bruno := ts.as("ana"), ts.as("bruno")
	var h houseJSON
	ana.do("POST", "/api/houses", houseInput{Name: "Apartment"}, &h)
	ana.do("POST", "/api/houses/"+h.ID+"/invites", map[string]string{"account_id": ts.accounts.account("bruno")}, nil)
	if code := bruno.do("POST", "/api/invites/"+h.ID+"/accept", nil, nil); code != 200 {
		t.Fatalf("bruno joins: %d", code)
	}
	return "/api/houses/" + h.ID
}

func TestLocations(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	base := newHouse(t, ts)
	ana, bruno, carla := ts.as("ana"), ts.as("bruno"), ts.as("carla")

	var locs struct{ Locations []locationJSON }
	if code := ana.do("GET", base+"/locations", nil, &locs); code != 200 || len(locs.Locations) != 3 ||
		locs.Locations[0].Kind != "fridge" || locs.Locations[1].Kind != "freezer" || locs.Locations[2].Kind != "pantry" {
		t.Fatalf("built-in places: %d %+v", code, locs)
	}
	if code := carla.do("GET", base+"/locations", nil, nil); code != 404 {
		t.Fatalf("outsider: %d", code)
	}
	var shelf locationJSON
	if code := bruno.do("POST", base+"/locations", locationInput{Name: " Laundry  shelf "}, &shelf); code != 201 || shelf.Name != "Laundry shelf" || shelf.Kind != "custom" {
		t.Fatalf("member adds a place: %d %+v", code, shelf)
	}
	var e errOut
	if code := ana.do("PATCH", base+"/locations/"+locs.Locations[0].ID, locationInput{Name: "Cold"}, &e); code != 409 || e.Code != "built_in_location" {
		t.Fatalf("rename the fridge: %d %+v", code, e)
	}
	if code := ana.do("PATCH", base+"/locations/"+shelf.ID, locationInput{Name: "Laundry"}, nil); code != 204 {
		t.Fatalf("rename: %d", code)
	}
	// An item in a deleted place stays, in no place.
	var it stockJSON
	ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Detergent", Category: "cleaning"}, LocationID: &shelf.ID}, &it)
	if it.LocationID == nil || *it.LocationID != shelf.ID {
		t.Fatalf("item in the shelf: %+v", it)
	}
	if code := ana.do("DELETE", base+"/locations/"+shelf.ID, nil, nil); code != 204 {
		t.Fatalf("delete: %d", code)
	}
	var stock stockOut
	ana.do("GET", base+"/stock", nil, &stock)
	if d := stock.find("Detergent"); d == nil || d.LocationID != nil {
		t.Fatalf("after deleting its place: %+v", stock)
	}
}

func TestStock(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	base := newHouse(t, ts)
	ana, bruno, carla := ts.as("ana"), ts.as("bruno"), ts.as("carla")
	today := domain.DateOf(time.Now())
	in := func(days int) *string { return s(today.AddDate(0, 0, days).Format(time.DateOnly)) }

	var milk stockJSON
	code := bruno.do("POST", base+"/stock", stockInput{
		itemFieldsJSON: itemFieldsJSON{Name: "Milk", Category: "dairy_eggs", Icon: "icon:milk", Quantity: f(1), Unit: "l"},
		MinQuantity:    f(2), ExpiresOn: in(2)}, &milk)
	if code != 201 || !milk.Low || !milk.Expiring || milk.Expired || milk.Quantity == nil || *milk.Quantity != 1 {
		t.Fatalf("add milk: %d %+v", code, milk)
	}
	var eggs stockJSON
	ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Eggs", Icon: "emoji:🥚"}, ExpiresOn: in(-1)}, &eggs)
	if !eggs.Expired || eggs.Low || eggs.Category != "other" {
		t.Fatalf("eggs: %+v", eggs)
	}

	var e errOut
	if code := ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "x", Unit: "ton"}}, &e); code != 400 || e.Code != "bad_item" {
		t.Fatalf("bad unit: %d %+v", code, e)
	}
	if code := ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "x", Icon: "photo:0b0c7e2a-6d1f-4c3b-9f0e-1a2b3c4d5e6f"}}, &e); code != 400 || e.Code != "bad_item" {
		t.Fatalf("someone else's photo: %d %+v", code, e)
	}
	if code := carla.do("GET", base+"/stock", nil, nil); code != 404 {
		t.Fatalf("outsider: %d", code)
	}

	// The house's warning before expiry changes what counts as expiring. Owner only.
	if code := bruno.do("PATCH", strings.TrimPrefix(base, ""), map[string]int{"expiring_days": 1}, &e); code != 403 {
		t.Fatalf("member changes the warning: %d", code)
	}
	var h houseJSON
	if code := ana.do("PATCH", base, map[string]int{"expiring_days": 1}, &h); code != 200 || h.ExpiringDays != 1 || h.Name != "Apartment" {
		t.Fatalf("owner changes the warning: %d %+v", code, h)
	}
	var stock stockOut
	ana.do("GET", base+"/stock", nil, &stock)
	if stock.ExpiringDays != 1 || stock.find("Milk").Expiring {
		t.Fatalf("milk in 2 days with a 1-day warning: %+v", stock)
	}

	// Update: more milk, no longer low; marking by hand makes it low again.
	upd := stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Milk", Category: "dairy_eggs", Icon: "icon:milk", Quantity: f(4), Unit: "l"}, MinQuantity: f(2)}
	if code := ana.do("PUT", base+"/stock/"+milk.ID, upd, &milk); code != 200 || milk.Low || milk.ExpiresOn != nil {
		t.Fatalf("update: %d %+v", code, milk)
	}
	if code := ana.do("POST", base+"/stock/"+milk.ID+"/low", map[string]bool{"low": true}, &milk); code != 200 || !milk.Low || !milk.MarkedLow {
		t.Fatalf("mark low: %d %+v", code, milk)
	}

	// To the list, once.
	var li listJSON
	if code := bruno.do("POST", base+"/stock/"+milk.ID+"/to-list", nil, &li); code != 200 || li.StockItemID == nil || *li.StockItemID != milk.ID ||
		li.Name != "Milk" || li.Quantity != nil || li.AddedBy.Handle != "bruno" {
		t.Fatalf("to list: %d %+v", code, li)
	}
	var again listJSON
	ana.do("POST", base+"/stock/"+milk.ID+"/to-list", nil, &again)
	if again.ID != li.ID {
		t.Fatalf("added twice: %+v %+v", li, again)
	}

	if code := ana.do("DELETE", base+"/stock/"+eggs.ID, nil, nil); code != 204 {
		t.Fatalf("delete: %d", code)
	}
	if code := ana.do("DELETE", base+"/stock/"+eggs.ID, nil, nil); code != 404 {
		t.Fatalf("delete twice: %d", code)
	}
}

func TestShoppingList(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno")
	base := newHouse(t, ts)
	ana, bruno := ts.as("ana"), ts.as("bruno")

	var milk stockJSON
	ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Milk", Category: "dairy_eggs", Quantity: f(1), Unit: "l"}, MarkedLow: true}, &milk)
	var rice stockJSON
	ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Rice", Quantity: f(500), Unit: "g"}}, &rice)

	add := func(c client, in listInput) listJSON {
		t.Helper()
		var out listJSON
		if code := c.do("POST", base+"/list", in, &out); code != 201 {
			t.Fatalf("add %s: %d", in.Name, code)
		}
		return out
	}
	milkLine := add(ana, listInput{itemFieldsJSON: itemFieldsJSON{Name: "Milk", Category: "dairy_eggs", Quantity: f(2), Unit: "l"}, StockItemID: &milk.ID})
	riceLine := add(bruno, listInput{itemFieldsJSON: itemFieldsJSON{Name: "rice", Quantity: f(1), Unit: "kg"}})
	tomatoes := add(bruno, listInput{itemFieldsJSON: itemFieldsJSON{Name: "Tomatoes", Category: "produce", Icon: "icon:tomato", Quantity: f(1), Unit: "kg"}})
	bread := add(ana, listInput{itemFieldsJSON: itemFieldsJSON{Name: "Bread", Category: "pantry"}})

	var edited listJSON
	if code := ana.do("PUT", base+"/list/"+bread.ID, listInput{itemFieldsJSON: itemFieldsJSON{Name: "Whole bread", Category: "pantry", Quantity: f(1), Unit: "un"}}, &edited); code != 200 || edited.Name != "Whole bread" {
		t.Fatalf("edit: %d %+v", code, edited)
	}
	for _, id := range []string{milkLine.ID, riceLine.ID, tomatoes.ID} {
		if code := bruno.do("POST", base+"/list/"+id+"/cart", map[string]bool{"in_cart": true}, nil); code != 204 {
			t.Fatalf("in cart: %d", code)
		}
	}
	var list listOut
	ana.do("GET", base+"/list", nil, &list)
	if len(list.Items) != 4 || !list.find("Milk").InCart || list.find("Whole bread").InCart {
		t.Fatalf("list: %+v", list)
	}

	// Finish: the cart goes into the stock and leaves the list; the rest stays.
	var done struct{ Finished int }
	if code := bruno.do("POST", base+"/list/finish", map[string]bool{"to_stock": true}, &done); code != 200 || done.Finished != 3 {
		t.Fatalf("finish: %d %+v", code, done)
	}
	ana.do("GET", base+"/list", nil, &list)
	if len(list.Items) != 1 || list.Items[0].Name != "Whole bread" {
		t.Fatalf("list after finishing: %+v", list)
	}
	var stock stockOut
	ana.do("GET", base+"/stock", nil, &stock)
	m, r, tom := stock.find("Milk"), stock.find("Rice"), stock.find("Tomatoes")
	switch {
	case m == nil || *m.Quantity != 3 || m.MarkedLow:
		t.Fatalf("milk: 1 l + 2 l, no longer marked low: %+v", m)
	case r == nil || *r.Quantity != 1 || r.Unit != "kg":
		t.Fatalf("rice found by name, units differ so the new amount wins: %+v", r)
	case tom == nil || tom.Icon != "icon:tomato" || tom.Category != "produce":
		t.Fatalf("tomatoes, new in the stock: %+v", tom)
	}

	// Without to_stock, the cart only leaves the list.
	bruno.do("POST", base+"/list/"+list.Items[0].ID+"/cart", map[string]bool{"in_cart": true}, nil)
	bruno.do("POST", base+"/list/finish", map[string]bool{"to_stock": false}, &done)
	ana.do("GET", base+"/stock", nil, &stock)
	if done.Finished != 1 || stock.find("Whole bread") != nil {
		t.Fatalf("finish without stock: %+v %+v", done, stock)
	}
	if code := ana.do("DELETE", base+"/list/"+bread.ID, nil, nil); code != 404 {
		t.Fatalf("already gone: %d", code)
	}
}

func TestPhotos(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	base := newHouse(t, ts)
	ana := ts.as("ana")
	post := func(c client, body []byte) (int, map[string]string) {
		req, _ := http.NewRequest("POST", c.url+base+"/photos", bytes.NewReader(body))
		req.Header.Set("Authorization", "Bearer "+c.token)
		req.Header.Set("Content-Type", "image/jpeg")
		res, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer res.Body.Close()
		var out map[string]string
		_ = decode(res, &out)
		return res.StatusCode, out
	}
	jpeg := append([]byte{0xFF, 0xD8, 0xFF, 0xE0}, bytes.Repeat([]byte{1}, 100)...)
	code, out := post(ana, jpeg)
	if code != 201 || !strings.HasPrefix(out["icon"], "photo:") {
		t.Fatalf("upload: %d %+v", code, out)
	}
	if code, out := post(ana, []byte("<svg/>")); code != 400 || out["code"] != "bad_photo" {
		t.Fatalf("not a jpeg: %d %+v", code, out)
	}
	if code, _ := post(ts.as("carla"), jpeg); code != 404 {
		t.Fatalf("outsider uploads: %d", code)
	}

	// Its icon works on an item; the picture is behind a redirect, for members only.
	var it stockJSON
	if code := ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Grandma's jam", Icon: out["icon"]}}, &it); code != 201 {
		t.Fatalf("photo icon: %d", code)
	}
	noRedirect := &http.Client{CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	get := func(c client, ids ...string) *http.Response {
		id := out["id"]
		if len(ids) > 0 {
			id = ids[0]
		}
		req, _ := http.NewRequest("GET", c.url+base+"/photos/"+id, nil)
		req.Header.Set("Authorization", "Bearer "+c.token)
		res, err := noRedirect.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		res.Body.Close()
		return res
	}
	if res := get(ts.as("bruno")); res.StatusCode != 302 || !strings.HasSuffix(res.Header.Get("Location"), "/photos/"+out["id"]) {
		t.Fatalf("member reads: %d %s", res.StatusCode, res.Header.Get("Location"))
	}
	if stored := ts.photos.data[strings.TrimPrefix(base, "/api/")+"/photos/"+out["id"]]; !strings.HasSuffix(string(stored), "512") {
		t.Fatalf("stored fitted to 512 px: %q", stored)
	}
	// A photo stored as JPEG before WebP keeps its .jpg key.
	old := "0b0c7e2a-6d1f-4c3b-9f0e-1a2b3c4d5e6f"
	if _, err := ts.db.Exec(t.Context(), `INSERT INTO photos (id, house_id, created_by, key_suffix)
		SELECT $1, house_id, created_by, '.jpg' FROM photos WHERE id = $2`, old, out["id"]); err != nil {
		t.Fatal(err)
	}
	if res := get(ts.as("bruno"), old); res.StatusCode != 302 || !strings.HasSuffix(res.Header.Get("Location"), "/photos/"+old+".jpg") {
		t.Fatalf("old jpeg: %d %s", res.StatusCode, res.Header.Get("Location"))
	}
	if res := get(ts.as("carla")); res.StatusCode != 404 {
		t.Fatalf("outsider reads: %d", res.StatusCode)
	}
}

func TestEvents(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	base := newHouse(t, ts)
	ana, bruno := ts.as("ana"), ts.as("bruno")

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	req, _ := http.NewRequestWithContext(ctx, "GET", bruno.url+base+"/events", nil)
	req.Header.Set("Authorization", "Bearer "+bruno.token)
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	if res.StatusCode != 200 || !strings.HasPrefix(res.Header.Get("Content-Type"), "text/event-stream") {
		t.Fatalf("events: %d %s", res.StatusCode, res.Header.Get("Content-Type"))
	}
	lines := bufio.NewScanner(res.Body)
	next := func() string {
		for lines.Scan() {
			if l := lines.Text(); strings.HasPrefix(l, "event: ") {
				return strings.TrimPrefix(l, "event: ")
			}
		}
		t.Fatal("stream ended")
		return ""
	}
	// Wait for the stream to be open before changing anything.
	if !lines.Scan() || lines.Text() != ": connected" {
		t.Fatalf("first line: %q", lines.Text())
	}
	ana.do("POST", base+"/list", listInput{itemFieldsJSON: itemFieldsJSON{Name: "Coffee"}}, nil)
	if got := next(); got != "list" {
		t.Fatalf("after a list change: %q", got)
	}
	ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Sugar"}}, nil)
	if got := next(); got != "stock" {
		t.Fatalf("after a stock change: %q", got)
	}

	if code := ts.as("carla").do("GET", base+"/events", nil, nil); code != 404 {
		t.Fatalf("outsider listens: %d", code)
	}
}
