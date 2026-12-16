package gemini

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// fakeGemini answers generateContent with answer, and keeps the request it got.
func fakeGemini(t *testing.T, status int, answer string) (*Client, *map[string]any) {
	t.Helper()
	var got map[string]any
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("x-goog-api-key") != "test-key" || !strings.HasSuffix(r.URL.Path, "/models/test-model:generateContent") {
			t.Errorf("request: %s %s", r.URL.Path, r.Header.Get("x-goog-api-key"))
		}
		_ = json.NewDecoder(r.Body).Decode(&got)
		w.WriteHeader(status)
		body, _ := json.Marshal(map[string]any{"candidates": []any{map[string]any{"content": map[string]any{"parts": []any{map[string]any{"text": answer}}}}}})
		w.Write(body)
	}))
	t.Cleanup(srv.Close)
	c := New("test-key", "test-model", []string{"milk", "rice"})
	c.Base = srv.URL
	return c, &got
}

func TestReadPhoto(t *testing.T) {
	answer := `{"is_receipt": true, "market_name": "Supermercado Central", "market_cnpj": "12.345.678/0001-90",
		"purchased_at": "2026-12-12T18:40:00-04:00", "total": 14.47, "access_key": "",
		"items": [
			{"raw_name": "LEITE INT 1L", "name": "Leite integral", "generic_name": " Leite integral  1 L", "gtin": "7891000100103", "category": "dairy_eggs", "icon": "milk", "quantity": 2, "unit": "l", "unit_price": 4.99, "total_price": 9.98},
			{"raw_name": "ARROZ T1 1KG", "name": "Arroz", "generic_name": "Arroz branco 1 kg", "gtin": "12345", "category": "pantry", "icon": "", "quantity": 1, "unit": "kg", "unit_price": null, "total_price": 4.49}
		]}`
	c, got := fakeGemini(t, 200, answer)
	read, err := c.ReadPhoto(context.Background(), []byte{0xFF, 0xD8, 0xFF}, usecase.Hints{KnownNames: []string{"Leite integral"}})
	if err != nil {
		t.Fatal(err)
	}
	if read.MarketName != "Supermercado Central" || read.PurchasedAt == nil || read.PurchasedAt.Day() != 12 || len(read.Lines) != 2 {
		t.Fatalf("read: %+v", read)
	}
	if l := read.Lines[0]; l.Name != "Leite integral" || l.Icon != "icon:milk" || *l.Quantity != 2 || l.Unit != "l" || l.TotalPrice != 9.98 {
		t.Fatalf("line: %+v", l)
	}
	if read.Lines[0].GTIN != "07891000100103" || read.Lines[0].GenericName != "Leite integral 1 L" || read.Lines[1].GTIN != "" {
		t.Fatalf("barcodes (an invalid one dropped) and generic names: %+v", read.Lines)
	}
	if read.Lines[1].Icon != "" || read.Lines[1].UnitPrice != nil {
		t.Fatalf("empty icon and unknown unit price: %+v", read.Lines[1])
	}
	// The request carried the photo, the house's names and a schema with the icons.
	b, _ := json.Marshal(*got)
	for _, want := range []string{`"mimeType":"image/jpeg"`, "Leite integral", `"responseJsonSchema"`, `"milk"`} {
		if !strings.Contains(string(b), want) {
			t.Errorf("request lacks %s", want)
		}
	}
}

func TestNotAReceiptAndFailures(t *testing.T) {
	c, _ := fakeGemini(t, 200, `{"is_receipt": false, "market_name": "", "market_cnpj": "", "purchased_at": "", "total": null, "access_key": "", "items": []}`)
	if _, err := c.ReadPhoto(context.Background(), []byte{0xFF, 0xD8, 0xFF}, usecase.Hints{}); err != domain.ErrNotAReceipt {
		t.Fatalf("not a receipt: %v", err)
	}
	c, _ = fakeGemini(t, 429, `quota`)
	if _, err := c.ReadText(context.Background(), "x", usecase.Hints{}); !errors.Is(err, domain.ErrAIUnavailable) {
		t.Fatalf("quota: %v", err)
	}
	c, _ = fakeGemini(t, 200, `not json`)
	if _, err := c.ReadText(context.Background(), "x", usecase.Hints{}); !errors.Is(err, domain.ErrAIUnavailable) {
		t.Fatalf("bad answer: %v", err)
	}
}

func TestReadStockPhoto(t *testing.T) {
	c, got := fakeGemini(t, 200, `{"items": [
		{"name": "Ovos", "category": "dairy_eggs", "icon": "", "quantity": 6, "unit": "un", "location": "fridge"},
		{"name": "Leite integral", "category": "dairy_eggs", "icon": "milk", "quantity": null, "unit": "", "location": ""}]}`)
	seen, err := c.ReadStockPhoto(context.Background(), []byte{0xFF, 0xD8, 0xFF}, usecase.Hints{KnownNames: []string{"Leite integral"}})
	if err != nil || len(seen) != 2 {
		t.Fatalf("%+v %v", seen, err)
	}
	if seen[0].Location != domain.LocationFridge || *seen[0].Quantity != 6 || seen[1].Icon != "icon:milk" || seen[1].Quantity != nil {
		t.Fatalf("suggestions: %+v", seen)
	}
	b, _ := json.Marshal(*got)
	if !strings.Contains(string(b), `"fridge"`) || !strings.Contains(string(b), "Leite integral") {
		t.Fatalf("request lacks the locations or the names")
	}
}

func TestGenerateRecipe(t *testing.T) {
	c, got := fakeGemini(t, 200, `{"title": "Omelete", "summary": "Rápida.", "servings": 2, "minutes": 999999,
		"ingredients": [{"name": "Ovos", "amount": "3"}, {"name": "água", "amount": "1 xícara"}], "steps": ["Bata os ovos.", "Frite."]}`)
	f, err := c.GenerateRecipe(context.Background(), usecase.RecipeIdea{Stock: []string{"Ovos", "Queijo"}, Expiring: []string{"Queijo"}, Hint: "jantar leve"})
	if err != nil || f.Title != "Omelete" || f.Minutes != domain.MinutesMax || len(f.Ingredients) != 2 || f.Ingredients[1].Name != "Água" || len(f.Steps) != 2 {
		t.Fatalf("%+v %v", f, err)
	}
	b, _ := json.Marshal(*got)
	if !strings.Contains(string(b), "Expiring soon: Queijo") || !strings.Contains(string(b), "jantar leve") || !strings.Contains(string(b), "Brazilian Portuguese") {
		t.Fatalf("request lacks the stock, the wish or the language")
	}
}
