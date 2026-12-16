package httpapi

import (
	"bytes"
	"net/http"
	"testing"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

func line(raw, name string, cat domain.Category, qty float64, unit domain.Unit, unitPrice, total float64) domain.ReceiptLine {
	q, up := qty, unitPrice
	return domain.ReceiptLine{RawName: raw, ItemFields: domain.ItemFields{Name: name, Category: cat, Quantity: &q, Unit: unit}, UnitPrice: &up, TotalPrice: total}
}

// postJPEG sends a fake JPEG as a receipt photo.
func postJPEG(t *testing.T, c client, path string, out any) int {
	t.Helper()
	req, _ := http.NewRequest("POST", c.url+path, bytes.NewReader([]byte{0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3}))
	req.Header.Set("Authorization", "Bearer "+c.token)
	req.Header.Set("Content-Type", "image/jpeg")
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	if out != nil {
		_ = decode(res, out)
	}
	return res.StatusCode
}

func TestReceiptPhotoToPurchase(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	base := newHouse(t, ts)
	ana, bruno := ts.as("ana"), ts.as("bruno")

	// The house has 1 l of milk (low) and milk and bread on the list.
	var milk stockJSON
	ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Leite integral", Category: "dairy_eggs", Quantity: f(1), Unit: "l"}, MarkedLow: true}, &milk)
	ana.do("POST", base+"/stock/"+milk.ID+"/to-list", nil, nil)
	ana.do("POST", base+"/list", listInput{itemFieldsJSON: itemFieldsJSON{Name: "Pão", Category: "pantry"}}, nil)
	ana.do("POST", base+"/list", listInput{itemFieldsJSON: itemFieldsJSON{Name: "Café", Category: "pantry"}}, nil)

	when := time.Date(2026, 12, 12, 18, 40, 0, 0, time.FixedZone("AMT", -4*3600))
	total := 22.46
	ts.reader.read = domain.ReceiptRead{MarketName: "Supermercado Central", MarketCNPJ: "12.345.678/0001-90", PurchasedAt: &when, Total: &total,
		AccessKey: "13261212345678000190650010000123451000123456",
		Lines: []domain.ReceiptLine{
			line("LEITE INT 1L", "Leite integral", domain.CategoryDairy, 2, "l", 4.99, 9.98),
			line("PAO FRANCES KG", "Pão", domain.CategoryPantry, 0.35, "kg", 18, 6.30),
			line("DETERG YPE 500ML", "Detergente", "toys", 1, "bottle", 2.49, 2.49), // a category the AI made up
			line("", "", domain.CategoryOther, 1, "", 3.69, 3.69),                   // no name at all: dropped
		}}

	var d draftJSON
	if code := postJPEG(t, bruno, base+"/receipts/photo", &d); code != 201 || len(d.Lines) != 3 || !d.HasPhoto || d.Market.CNPJ != "12345678000190" {
		t.Fatalf("read photo: %d %+v", code, d)
	}
	if d.Lines[2].Category != "other" || !d.Lines[0].ToStock {
		t.Fatalf("tidied lines: %+v", d.Lines)
	}
	if len(ts.reader.hints.KnownNames) == 0 || ts.reader.hints.KnownNames[0] != "Leite integral" {
		t.Fatalf("hints: %+v", ts.reader.hints)
	}
	var drafts struct{ Drafts []draftJSON }
	if ana.do("GET", base+"/receipts", nil, &drafts); len(drafts.Drafts) != 1 {
		t.Fatalf("drafts: %+v", drafts)
	}
	if code := ts.as("carla").do("GET", base+"/receipts/"+d.ID, nil, nil); code != 404 {
		t.Fatalf("outsider: %d", code)
	}
	if len(ts.photos.data) != 1 {
		t.Fatalf("photo kept while waiting: %d", len(ts.photos.data))
	}

	// Review: rename the detergent, keep it out of the stock, then confirm.
	lines := d.Lines
	lines[2].Name, lines[2].Category, lines[2].ToStock = "Detergente líquido", "cleaning", false
	var p purchaseJSON
	if code := ana.do("POST", base+"/receipts/"+d.ID+"/confirm", map[string]any{"market_name": "Central", "lines": lines}, &p); code != 201 ||
		p.Market.Name != "Central" || p.Total != 22.46 || p.ItemCount != 3 || !p.PurchasedAt.Equal(when) {
		t.Fatalf("confirm: %d %+v", code, p)
	}
	if len(ts.photos.data) != 0 {
		t.Fatalf("photo deleted after review: %d", len(ts.photos.data))
	}
	if code := ana.do("GET", base+"/receipts/"+d.ID, nil, nil); code != 404 {
		t.Fatalf("draft gone: %d", code)
	}

	var stock stockOut
	ana.do("GET", base+"/stock", nil, &stock)
	if m := stock.find("Leite integral"); m == nil || *m.Quantity != 3 || m.MarkedLow {
		t.Fatalf("milk restocked: %+v", m)
	}
	if p := stock.find("Pão"); p == nil || *p.Quantity != 0.35 {
		t.Fatalf("bread, new: %+v", p)
	}
	if stock.find("Detergente líquido") != nil {
		t.Fatal("the detergent stayed out of the stock")
	}
	var list listOut
	ana.do("GET", base+"/list", nil, &list)
	if len(list.Items) != 1 || list.Items[0].Name != "Café" {
		t.Fatalf("milk and bread left the list: %+v", list)
	}

	// The same receipt again is refused.
	var e errOut
	if code := postJPEG(t, bruno, base+"/receipts/photo", &e); code != 409 || e.Code != "receipt_added" {
		t.Fatalf("again: %d %+v", code, e)
	}

	// Prices: milk at another market, cheaper.
	later := when.Add(48 * time.Hour)
	ts.reader.read = domain.ReceiptRead{MarketName: "Atacado Norte", MarketCNPJ: "98765432000110", PurchasedAt: &later,
		Lines: []domain.ReceiptLine{line("LEITE INTEGRAL", "Leite integral", domain.CategoryDairy, 4, "l", 4.29, 17.16)}}
	postJPEG(t, ana, base+"/receipts/photo", &d)
	ana.do("POST", base+"/receipts/"+d.ID+"/confirm", map[string]any{"lines": d.Lines}, &p)
	if p.Market.Name != "Atacado Norte" || p.Total != 17.16 {
		t.Fatalf("second purchase: %+v", p)
	}

	var products struct {
		Products []struct {
			Name    string
			Markets []priceJSON
		}
	}
	ana.do("GET", base+"/prices?q=leite", nil, &products)
	if len(products.Products) != 1 || len(products.Products[0].Markets) != 2 || products.Products[0].Markets[0].Market.Name != "Atacado Norte" ||
		*products.Products[0].Markets[0].UnitPrice != 4.29 {
		t.Fatalf("milk by market, cheapest first: %+v", products)
	}
	var history struct{ Prices []priceJSON }
	ana.do("GET", base+"/prices/history?name=LEITE%20INTEGRAL", nil, &history)
	if len(history.Prices) != 2 || history.Prices[0].Market.Name != "Atacado Norte" {
		t.Fatalf("history, newest first: %+v", history)
	}
	var purchases struct{ Purchases []purchaseJSON }
	ana.do("GET", base+"/purchases", nil, &purchases)
	if len(purchases.Purchases) != 2 {
		t.Fatalf("purchases: %+v", purchases)
	}
	var detail struct {
		Purchase purchaseJSON
		Items    []map[string]any
	}
	ana.do("GET", base+"/purchases/"+purchases.Purchases[1].ID, nil, &detail)
	if len(detail.Items) != 3 || detail.Items[2]["name"] != "Detergente líquido" || detail.Items[0]["raw_name"] != "LEITE INT 1L" {
		t.Fatalf("purchase detail: %+v", detail)
	}
	var spent struct {
		Month     string
		Total     float64
		Purchases int
		Markets   int
	}
	ana.do("GET", base+"/spending?month=2026-12", nil, &spent)
	if spent.Purchases != 2 || spent.Markets != 2 || spent.Total < 39.61 || spent.Total > 39.63 {
		t.Fatalf("spending: %+v", spent)
	}
}

func TestReceiptDraftsAndNFCe(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno")
	base := newHouse(t, ts)
	ana := ts.as("ana")
	var e errOut

	ts.reader.read = domain.ReceiptRead{}
	if code := postJPEG(t, ana, base+"/receipts/photo", &e); code != 422 || e.Code != "not_a_receipt" {
		t.Fatalf("not a receipt: %d %+v", code, e)
	}
	if len(ts.photos.data) != 0 {
		t.Fatalf("photo of a non-receipt kept: %d", len(ts.photos.data))
	}
	ts.reader.err = domain.ErrAIUnavailable
	if code := postJPEG(t, ana, base+"/receipts/photo", &e); code != 503 || e.Code != "ai_unavailable" {
		t.Fatalf("AI down: %d %+v", code, e)
	}
	ts.reader.err = nil

	// Discarding drops the draft and its photo.
	ts.reader.read = domain.ReceiptRead{MarketName: "Feira", Lines: []domain.ReceiptLine{line("BANANA", "Banana", domain.CategoryProduce, 1, "dozen", 6, 6)}}
	var d draftJSON
	postJPEG(t, ana, base+"/receipts/photo", &d)
	if code := ana.do("DELETE", base+"/receipts/"+d.ID, nil, nil); code != 204 || len(ts.photos.data) != 0 {
		t.Fatalf("discard: %d, %d photos", code, len(ts.photos.data))
	}

	// NFC-e: only listed sites; the link's key is the one kept.
	if code := ana.do("POST", base+"/receipts/nfce", map[string]string{"url": "https://example.test/x"}, &e); code != 400 || e.Code != "nfce_state" {
		t.Fatalf("other state: %d %+v", code, e)
	}
	ts.nfce.key = "35261298765432000110650010000999991000999999"
	if code := ana.do("POST", base+"/receipts/nfce", map[string]string{"url": "https://sefaz.example/qr?p=1"}, &d); code != 201 || d.Source != "nfce" || !d.HasAccess || d.HasPhoto {
		t.Fatalf("nfce: %d %+v", code, d)
	}
	ana.do("POST", base+"/receipts/"+d.ID+"/confirm", map[string]any{"lines": d.Lines}, nil)
	if code := ana.do("POST", base+"/receipts/nfce", map[string]string{"url": "https://sefaz.example/qr?p=1"}, &e); code != 409 {
		t.Fatalf("nfce twice: %d %+v", code, e)
	}

	// Drafts nobody reviews go after a week, with their photos.
	postJPEG(t, ana, base+"/receipts/photo", &d)
	ts.receiptsNow(time.Now().Add(8 * 24 * time.Hour))
	if err := ts.receipts.CleanExpiredDrafts(t.Context()); err != nil {
		t.Fatal(err)
	}
	if code := ana.do("GET", base+"/receipts/"+d.ID, nil, nil); code != 404 || len(ts.photos.data) != 0 {
		t.Fatalf("expired draft: %d, %d photos", code, len(ts.photos.data))
	}
}
