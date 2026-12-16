package httpapi

import (
	"testing"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

type listPricesOut struct {
	Estimate float64
	Covered  int
	Of       int
	Items    []struct {
		ItemID  string `json:"item_id"`
		Product string
		Cost    float64
		Markets []struct {
			Market  marketJSON
			Price   float64
			Samples int
		}
	}
	Markets []struct {
		Market  marketJSON
		Total   float64
		Covered int
	}
}

func TestPriceBase(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla", "davi")
	houses := map[string]string{}
	for _, h := range []string{"ana", "bruno", "carla", "davi"} {
		var hj houseJSON
		ts.as(h).do("POST", "/api/houses", houseInput{Name: h + "'s"}, &hj)
		houses[h] = "/api/houses/" + hj.ID
	}
	const central, bairro = "11.111.111/0001-11", "22.222.222/0001-22"
	const milkGTIN = "7891000100103"
	when := time.Now().Add(-24 * time.Hour)
	milk := func(generic string, price float64) domain.ReceiptLine {
		l := line("LEITE INT 1L", "Leite integral", domain.CategoryDairy, 1, "un", price, price)
		l.GTIN, l.GenericName = domain.CleanGTIN(milkGTIN), generic
		return l
	}
	rice := func(price float64) domain.ReceiptLine {
		l := line("ARROZ T1 5KG", "Arroz", domain.CategoryPantry, 1, "un", price, price)
		l.GenericName = "Arroz branco 5 kg"
		return l
	}
	buy := func(who, cnpj, market string, lines ...domain.ReceiptLine) {
		t.Helper()
		c := ts.as(who)
		ts.reader.read = domain.ReceiptRead{MarketName: market, MarketCNPJ: cnpj, PurchasedAt: &when, Lines: lines}
		var d draftJSON
		if code := postJPEG(t, c, houses[who]+"/receipts/photo", &d); code != 201 {
			t.Fatalf("read: %d", code)
		}
		// The app sends the lines back without barcodes or generic names: they come from the reading.
		if code := c.do("POST", houses[who]+"/receipts/"+d.ID+"/confirm", map[string]any{"lines": d.Lines}, nil); code != 201 {
			t.Fatalf("confirm: %d", code)
		}
	}
	buy("ana", central, "Central", milk("Leite integral 1 L", 5))
	// Bruno's milk reads with other words, but the same barcode keeps one name.
	buy("bruno", central, "Central", milk("Leite Integral 1L", 6))
	buy("bruno", bairro, "Bairro", milk("Leite integral 1L", 4))
	buy("bruno", "", "Feira", milk("Leite integral 1 L", 3)) // no CNPJ: Bruno's own
	buy("carla", bairro, "Bairro", milk("Leite integral 1 L", 4.5))
	buy("carla", central, "Central", milk("Leite integral 1 L", 7))
	buy("davi", bairro, "Bairro", rice(25))

	ana := ts.as("ana")
	ana.do("POST", houses["ana"]+"/list", listInput{itemFieldsJSON: itemFieldsJSON{Name: "Leite integral", Category: "dairy_eggs", Quantity: f(2)}}, nil)
	ana.do("POST", houses["ana"]+"/list", listInput{itemFieldsJSON: itemFieldsJSON{Name: "Arroz", Category: "pantry"}}, nil)
	ana.do("POST", houses["ana"]+"/list", listInput{itemFieldsJSON: itemFieldsJSON{Name: "Café", Category: "pantry"}}, nil)

	var out listPricesOut
	if code := ana.do("GET", houses["ana"]+"/list/prices", nil, &out); code != 200 {
		t.Fatalf("prices: %d", code)
	}
	// Milk: Central (5 own, 6 and 7 from two other houses) averages 6; Bairro (two other houses)
	// 4.25; Bruno's fair stays his. Rice: only Davi bought it, so Ana can't see it yet.
	if out.Of != 3 || out.Covered != 1 || len(out.Items) != 1 {
		t.Fatalf("covered: %+v", out)
	}
	m := out.Items[0]
	if m.Product != "Leite integral 1 L" || len(m.Markets) != 2 || m.Markets[0].Market.Name != "Bairro" || m.Markets[0].Price != 4.25 ||
		m.Markets[1].Price != 6 || m.Markets[1].Samples != 3 || m.Cost != 8.5 {
		t.Fatalf("milk: %+v", m)
	}

	// A second house buys rice there: now it counts, found by its generic name.
	buy("carla", bairro, "Bairro", rice(27))
	ana.do("GET", houses["ana"]+"/list/prices", nil, &out)
	if out.Covered != 2 || out.Estimate != 34.5 || out.Items[1].Product != "Arroz branco 5 kg" || out.Items[1].Cost != 26 {
		t.Fatalf("with rice: %+v", out)
	}
	if out.Markets[0].Market.Name != "Bairro" || out.Markets[0].Covered != 2 || out.Markets[0].Total != 34.5 ||
		out.Markets[1].Market.Name != "Central" || out.Markets[1].Total != 12 {
		t.Fatalf("best market for the list: %+v", out.Markets)
	}

	// Bruno sees his own fair; nobody else does.
	bruno := ts.as("bruno")
	bruno.do("POST", houses["bruno"]+"/list", listInput{itemFieldsJSON: itemFieldsJSON{Name: "Leite integral", Category: "dairy_eggs"}}, nil)
	bruno.do("GET", houses["bruno"]+"/list/prices", nil, &out)
	if len(out.Items) != 1 || out.Items[0].Markets[0].Market.Name != "Feira" || out.Items[0].Markets[0].Price != 3 {
		t.Fatalf("bruno's fair: %+v", out)
	}
	if code := ts.as("carla").do("GET", houses["ana"]+"/list/prices", nil, nil); code != 404 {
		t.Fatalf("outsider: %d", code)
	}
}
