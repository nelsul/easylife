package domain

import (
	"strings"
	"time"
	"unicode"
)

// A receipt comes in as a photo (read by AI) or by its NFC-e QR code (the receipt fetched from
// the state's SEFAZ site). Either way it becomes a draft the person reviews; on confirming, it is
// a purchase: its market, its items and their prices, which feed the price history. The photo is
// kept only while the draft waits for review.

// ReceiptSource is how a receipt came in.
type ReceiptSource string

const (
	SourcePhoto ReceiptSource = "photo"
	SourceNFCe  ReceiptSource = "nfce"
)

// ReceiptLine is one item bought, as read from a receipt and then reviewed.
type ReceiptLine struct {
	// RawName is the item as printed ("LEITE INT PIRAC 1L"); Name is how people call it
	// ("Leite integral"), the key of the price history.
	RawName string
	ItemFields
	// UnitPrice is the price of one unit of Quantity (per kg, per item...), when known.
	UnitPrice  *float64
	TotalPrice float64
	// ToStock: on confirming, the item goes into the stock (and leaves the shopping list).
	ToStock bool
	// GTIN is the barcode (14 digits), when the receipt shows a valid one. GenericName is the
	// product as the price base knows it, the same in every house ("Leite integral 1 L").
	// PriceKey groups the line's prices across houses; it is set on confirming.
	GTIN        string
	GenericName string
	PriceKey    string
}

// ReceiptRead is what was read from a receipt.
type ReceiptRead struct {
	MarketName  string
	MarketCNPJ  string // 14 digits, or empty
	PurchasedAt *time.Time
	Total       *float64
	// AccessKey is the NFC-e's 44-digit key, when known: the same receipt can't be added twice.
	AccessKey string
	Lines     []ReceiptLine
}

// ReceiptDraft is a receipt waiting for the person's review.
type ReceiptDraft struct {
	ID     string
	Source ReceiptSource
	ReceiptRead
	HasPhoto  bool
	CreatedBy User
	CreatedAt time.Time
}

// Market is a shop, known by its CNPJ when the receipt has one.
type Market struct {
	ID   string
	CNPJ string
	Name string
}

// Purchase is a confirmed receipt.
type Purchase struct {
	ID          string
	Source      ReceiptSource
	Market      Market
	PurchasedAt time.Time
	Total       float64
	ItemCount   int
	CreatedBy   User
}

// PurchaseItem is one line of a purchase.
type PurchaseItem struct {
	RawName string
	ItemFields
	UnitPrice  *float64
	TotalPrice float64
}

// PricePoint is what a product cost in one purchase.
type PricePoint struct {
	PurchaseID  string
	Market      Market
	PurchasedAt time.Time
	Quantity    *float64
	Unit        Unit
	UnitPrice   *float64
	TotalPrice  float64
}

// ProductPrices is a product the house bought, with its latest price at each market.
type ProductPrices struct {
	Name     string
	Category Category
	Icon     string
	Latest   []PricePoint // one per market, cheapest unit price first
}

// Spending is what a house spent in a period.
type Spending struct {
	Total     float64
	Purchases int
	Markets   int
}

// Limits on receipts.
const (
	ReceiptPhotoMax = 4 << 20 // the apps send ~1600 px JPEGs
	ReceiptLinesMax = 300
	DraftTTL        = 7 * 24 * time.Hour // unreviewed drafts (and their photos) go after this
	priceMax        = 1_000_000
)

// CleanCNPJ keeps the 14 digits of a CNPJ, or answers empty.
func CleanCNPJ(s string) string {
	d := digits(s)
	if len(d) != 14 {
		return ""
	}
	return d
}

// CleanAccessKey keeps an NFC-e's 44-digit access key, or answers empty.
func CleanAccessKey(s string) string {
	d := digits(s)
	if len(d) != 44 {
		return ""
	}
	return d
}

func digits(s string) string {
	return strings.Map(func(r rune) rune {
		if unicode.IsDigit(r) && r < 128 {
			return r
		}
		return -1
	}, s)
}

// CleanMarketName tidies a market's name.
func CleanMarketName(s string) string {
	s = strings.Join(strings.Fields(s), " ")
	if r := []rune(s); len(r) > 120 {
		s = string(r[:120])
	}
	return s
}

// Clean checks and tidies a reviewed receipt line.
func (l ReceiptLine) Clean() (ReceiptLine, error) {
	f, err := l.ItemFields.Clean()
	if err != nil {
		return l, err
	}
	l.ItemFields = f
	l.RawName = strings.Join(strings.Fields(l.RawName), " ")
	if r := []rune(l.RawName); len(r) > 120 {
		l.RawName = string(r[:120])
	}
	if l.TotalPrice < 0 || l.TotalPrice > priceMax || (l.UnitPrice != nil && (*l.UnitPrice < 0 || *l.UnitPrice > priceMax)) {
		return l, ErrBadItem
	}
	return l, nil
}

var (
	// ErrNotAReceipt: nothing that looks like a receipt was found.
	ErrNotAReceipt = &Error{"not_a_receipt"}
	// ErrReceiptAdded: this receipt (same NFC-e key) is already a purchase of the house.
	ErrReceiptAdded = &Error{"receipt_added"}
	// ErrNFCeState: the QR code is from a state whose SEFAZ site isn't read yet, or isn't one.
	ErrNFCeState = &Error{"nfce_state"}
	// ErrNFCeUnavailable: the SEFAZ site didn't answer, or answered something unexpected.
	ErrNFCeUnavailable = &Error{"nfce_unavailable"}
	// ErrAIUnavailable: the AI provider couldn't be asked.
	ErrAIUnavailable = &Error{"ai_unavailable"}
	// ErrBadReceiptPhoto: a receipt photo must be a JPEG of at most ReceiptPhotoMax.
	ErrBadReceiptPhoto = &Error{"bad_receipt_photo"}
)
