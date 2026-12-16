// Package gemini is EasyLife's AI provider: Google Gemini over its REST API. It implements the
// use cases' AI ports (usecase.ReceiptReader); nothing outside this package knows Gemini exists,
// so another provider only needs another adapter.
package gemini

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// DefaultModel reads receipts and photos well and fast. GEMINI_MODEL overrides it.
const DefaultModel = "gemini-3.8-flash"

// Client calls generateContent with a JSON Schema for the answer.
type Client struct {
	Key   string
	Model string
	// Base is the API's address; tests point it at a fake server.
	Base string
	HTTP *http.Client
	// Icons are the app's food icon names, offered to the model for each item.
	Icons []string
}

func New(key, model string, icons []string) *Client {
	if model == "" {
		model = DefaultModel
	}
	return &Client{Key: key, Model: model, Base: "https://generativelanguage.googleapis.com", HTTP: &http.Client{Timeout: 90 * time.Second}, Icons: icons}
}

type part struct {
	Text       string      `json:"text,omitempty"`
	InlineData *inlineData `json:"inlineData,omitempty"`
}

type inlineData struct {
	MimeType string `json:"mimeType"`
	Data     string `json:"data"`
}

// generate asks the model and decodes its JSON answer into out. Reading wants it literal.
func (c *Client) generate(ctx context.Context, system string, parts []part, schema map[string]any, out any) error {
	return c.generateAt(ctx, 0.1, system, parts, schema, out)
}

// generateAt is generate at a temperature: higher for writing, where variety helps.
func (c *Client) generateAt(ctx context.Context, temperature float64, system string, parts []part, schema map[string]any, out any) error {
	body := map[string]any{
		"systemInstruction": map[string]any{"parts": []part{{Text: system}}},
		"contents":          []map[string]any{{"role": "user", "parts": parts}},
		"generationConfig": map[string]any{
			"responseMimeType":   "application/json",
			"responseJsonSchema": schema,
			"temperature":        temperature,
			"maxOutputTokens":    16384,
		},
	}
	b, err := json.Marshal(body)
	if err != nil {
		return err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, fmt.Sprintf("%s/v1beta/models/%s:generateContent", c.Base, c.Model), bytes.NewReader(b))
	if err != nil {
		return err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("x-goog-api-key", c.Key)
	res, err := c.HTTP.Do(req)
	if err != nil {
		return fmt.Errorf("%w: gemini: %v", domain.ErrAIUnavailable, err)
	}
	defer res.Body.Close()
	raw, err := io.ReadAll(io.LimitReader(res.Body, 4<<20))
	if err != nil {
		return fmt.Errorf("%w: gemini: %v", domain.ErrAIUnavailable, err)
	}
	if res.StatusCode/100 != 2 {
		// The body may echo the request's text: only its first line goes to the log.
		first, _, _ := strings.Cut(string(raw[:min(len(raw), 200)]), "\n")
		return fmt.Errorf("%w: gemini: HTTP %d: %s", domain.ErrAIUnavailable, res.StatusCode, first)
	}
	var r struct {
		Candidates []struct {
			Content struct {
				Parts []struct {
					Text string `json:"text"`
				} `json:"parts"`
			} `json:"content"`
			FinishReason string `json:"finishReason"`
		} `json:"candidates"`
	}
	if err := json.Unmarshal(raw, &r); err != nil {
		return fmt.Errorf("%w: gemini: %v", domain.ErrAIUnavailable, err)
	}
	var text strings.Builder
	if len(r.Candidates) > 0 {
		for _, p := range r.Candidates[0].Content.Parts {
			text.WriteString(p.Text)
		}
	}
	if text.Len() == 0 {
		return fmt.Errorf("%w: gemini: empty answer", domain.ErrAIUnavailable)
	}
	if err := json.Unmarshal([]byte(text.String()), out); err != nil {
		return fmt.Errorf("%w: gemini: answer isn't the asked JSON: %v", domain.ErrAIUnavailable, err)
	}
	return nil
}

// Receipts

var categories = []string{"produce", "dairy_eggs", "meat_fish", "pantry", "drinks", "cleaning", "hygiene", "other"}
var units = []string{"un", "g", "kg", "ml", "l", "pack", "box", "dozen", "can", "bottle"}

func (c *Client) receiptSchema() map[string]any {
	str := map[string]any{"type": "string"}
	num := map[string]any{"type": []string{"number", "null"}}
	return map[string]any{
		"type": "object",
		"properties": map[string]any{
			"is_receipt":   map[string]any{"type": "boolean"},
			"market_name":  str,
			"market_cnpj":  str,
			"purchased_at": map[string]any{"type": "string", "description": "ISO 8601 with the time and offset, or empty"},
			"total":        num,
			"access_key":   str,
			"items": map[string]any{"type": "array", "items": map[string]any{
				"type": "object",
				"properties": map[string]any{
					"raw_name":     str,
					"name":         str,
					"generic_name": str,
					"gtin":         str,
					"category":     map[string]any{"type": "string", "enum": categories},
					"icon":         map[string]any{"type": "string", "enum": append([]string{""}, c.Icons...)},
					"quantity":     num,
					"unit":         map[string]any{"type": "string", "enum": append([]string{""}, units...)},
					"unit_price":   num,
					"total_price":  map[string]any{"type": "number"},
				},
				"required": []string{"raw_name", "name", "generic_name", "gtin", "category", "icon", "quantity", "unit", "unit_price", "total_price"},
			}},
		},
		"required": []string{"is_receipt", "market_name", "market_cnpj", "purchased_at", "total", "access_key", "items"},
	}
}

const receiptPrompt = `You read Brazilian grocery receipts (cupom fiscal / NFC-e) for a household app.
Answer with the receipt's data only, as the JSON schema asks. If the input isn't a receipt, set is_receipt to false and leave the rest empty.

- market_name: the shop's trading name as people say it (e.g. "Supermercado Central"), not the legal name with LTDA when a shorter one is printed.
- market_cnpj: the shop's CNPJ, digits only. purchased_at: the date and time of the sale, ISO 8601 with the -03:00 or -04:00 offset of the shop's state. total: the amount paid, after discounts.
- access_key: the 44-digit "chave de acesso", digits only, or empty.
- items: one per product line, in order. Ignore lines that aren't products (taxes, payment, change, "desconto" totals); apply an item's own discount to its total_price.
  - raw_name: the line's description exactly as printed.
  - name: what people at home call it, in Brazilian Portuguese, short, sentence case, without brand or size unless they matter ("Leite integral", "Arroz", "Peito de frango", "Detergente"). When the house already uses a name for the same product (listed below), use exactly that name.
  - generic_name: the product as any household would name it, for comparing prices between shops: Brazilian Portuguese, sentence case, no brand, with the package size when it has one, in g, kg, ml, L or un ("Leite integral 1 L", "Arroz branco 5 kg", "Ovos brancos 12 un", "Tomate", "Detergente 500 ml"). Products sold by weight have no size ("Tomate", "Peito de frango").
  - gtin: the product's barcode (EAN/GTIN: 8, 12, 13 or 14 digits) when the line or the page shows it, digits only; empty when there is none or only the shop's own code.
  - category and icon: from the lists; icon empty when none fits.
  - quantity and unit: the amount bought, in the item's real unit when the line shows it (2 un, 0.734 kg, a 1 l bottle counts as 1 bottle or 1 l as fits best); unit_price: the price of one unit of quantity; total_price: what the line cost.
Never invent data: leave a field empty or null when the receipt doesn't show it.`

type receiptAnswer struct {
	IsReceipt   bool     `json:"is_receipt"`
	MarketName  string   `json:"market_name"`
	MarketCNPJ  string   `json:"market_cnpj"`
	PurchasedAt string   `json:"purchased_at"`
	Total       *float64 `json:"total"`
	AccessKey   string   `json:"access_key"`
	Items       []struct {
		RawName     string   `json:"raw_name"`
		Name        string   `json:"name"`
		GenericName string   `json:"generic_name"`
		GTIN        string   `json:"gtin"`
		Category    string   `json:"category"`
		Icon        string   `json:"icon"`
		Quantity    *float64 `json:"quantity"`
		Unit        string   `json:"unit"`
		UnitPrice   *float64 `json:"unit_price"`
		TotalPrice  float64  `json:"total_price"`
	} `json:"items"`
}

func (a receiptAnswer) read() (domain.ReceiptRead, error) {
	if !a.IsReceipt || len(a.Items) == 0 {
		return domain.ReceiptRead{}, domain.ErrNotAReceipt
	}
	r := domain.ReceiptRead{MarketName: a.MarketName, MarketCNPJ: a.MarketCNPJ, Total: a.Total, AccessKey: a.AccessKey}
	if t, err := time.Parse(time.RFC3339, a.PurchasedAt); err == nil {
		r.PurchasedAt = &t
	}
	for _, it := range a.Items {
		icon := ""
		if it.Icon != "" {
			icon = "icon:" + it.Icon
		}
		r.Lines = append(r.Lines, domain.ReceiptLine{RawName: it.RawName, GTIN: domain.CleanGTIN(it.GTIN), GenericName: domain.CleanGenericName(it.GenericName),
			ItemFields: domain.ItemFields{Name: it.Name, Category: domain.Category(it.Category), Icon: icon, Quantity: it.Quantity, Unit: domain.Unit(it.Unit)},
			UnitPrice:  it.UnitPrice, TotalPrice: it.TotalPrice})
	}
	return r, nil
}

func knownNames(h usecase.Hints) string {
	if len(h.KnownNames) == 0 {
		return "Names the house already uses: none yet."
	}
	return "Names the house already uses: " + strings.Join(h.KnownNames, "; ") + "."
}

func (c *Client) ReadPhoto(ctx context.Context, jpeg []byte, hints usecase.Hints) (domain.ReceiptRead, error) {
	var a receiptAnswer
	parts := []part{
		{InlineData: &inlineData{MimeType: "image/jpeg", Data: base64.StdEncoding.EncodeToString(jpeg)}},
		{Text: "Read this receipt photo. " + knownNames(hints)},
	}
	if err := c.generate(ctx, receiptPrompt, parts, c.receiptSchema(), &a); err != nil {
		return domain.ReceiptRead{}, err
	}
	return a.read()
}

func (c *Client) ReadText(ctx context.Context, text string, hints usecase.Hints) (domain.ReceiptRead, error) {
	var a receiptAnswer
	parts := []part{{Text: "This is the text of an NFC-e page from a SEFAZ site; its data is exact. " + knownNames(hints) +
		"\n\n<receipt>\n" + text + "\n</receipt>"}}
	if err := c.generate(ctx, receiptPrompt, parts, c.receiptSchema(), &a); err != nil {
		return domain.ReceiptRead{}, err
	}
	return a.read()
}

// Stock photos

func (c *Client) stockSchema() map[string]any {
	return map[string]any{
		"type": "object",
		"properties": map[string]any{
			"items": map[string]any{"type": "array", "items": map[string]any{
				"type": "object",
				"properties": map[string]any{
					"name":     map[string]any{"type": "string"},
					"category": map[string]any{"type": "string", "enum": categories},
					"icon":     map[string]any{"type": "string", "enum": append([]string{""}, c.Icons...)},
					"quantity": map[string]any{"type": []string{"number", "null"}},
					"unit":     map[string]any{"type": "string", "enum": append([]string{""}, units...)},
					"location": map[string]any{"type": "string", "enum": []string{"", "fridge", "freezer", "pantry"}},
				},
				"required": []string{"name", "category", "icon", "quantity", "unit", "location"},
			}},
		},
		"required": []string{"items"},
	}
}

const stockPrompt = `You list the groceries and household products in a photo, for a household app that keeps the home's stock (fridge, freezer, pantry).
Answer with the items only, as the JSON schema asks; an empty list when the photo shows none.

- One entry per kind of product you can actually see (six eggs are one entry with quantity 6). Skip what you can't identify, furniture, appliances and packaging without a product.
- name: what people at home call it, in Brazilian Portuguese, short, sentence case, without brand unless it matters ("Leite integral", "Ovos", "Manteiga", "Detergente"). When the house already has the product (names listed below), use exactly that name.
- category and icon: from the lists; icon empty when none fits.
- quantity and unit: only when you can count or read them (6 un, 2 bottle, 1 kg on a label); else null and empty.
- location: fridge when the photo is the inside of a fridge, freezer for a freezer, pantry for shelves or cupboards; empty for groceries on a table or a bag.`

func (c *Client) ReadStockPhoto(ctx context.Context, jpeg []byte, hints usecase.Hints) ([]domain.StockSuggestion, error) {
	var a struct {
		Items []struct {
			Name     string   `json:"name"`
			Category string   `json:"category"`
			Icon     string   `json:"icon"`
			Quantity *float64 `json:"quantity"`
			Unit     string   `json:"unit"`
			Location string   `json:"location"`
		} `json:"items"`
	}
	parts := []part{
		{InlineData: &inlineData{MimeType: "image/jpeg", Data: base64.StdEncoding.EncodeToString(jpeg)}},
		{Text: "List the items in this photo. " + knownNames(hints)},
	}
	if err := c.generate(ctx, stockPrompt, parts, c.stockSchema(), &a); err != nil {
		return nil, err
	}
	out := make([]domain.StockSuggestion, 0, len(a.Items))
	for _, it := range a.Items {
		icon := ""
		if it.Icon != "" {
			icon = "icon:" + it.Icon
		}
		out = append(out, domain.StockSuggestion{
			ItemFields: domain.ItemFields{Name: it.Name, Category: domain.Category(it.Category), Icon: icon, Quantity: it.Quantity, Unit: domain.Unit(it.Unit)},
			Location:   domain.LocationKind(it.Location),
		})
	}
	return out, nil
}
