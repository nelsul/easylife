package usecase

import (
	"context"
	"fmt"
	"strings"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// Receipts turns receipts into purchases: read (photo or NFC-e), reviewed by the person, then
// confirmed into the price history, the stock and the shopping list.
type Receipts struct {
	Houses HouseRepository
	Repo   ReceiptRepository
	Stock  StockRepository
	Reader ReceiptReader // nil when no AI is set up
	NFCe   NFCeFetcher
	Photos PhotoStore
	Events Events
	Now    func() time.Time
}

func (r *Receipts) now() time.Time {
	if r.Now != nil {
		return r.Now()
	}
	return time.Now()
}

func (r *Receipts) member(ctx context.Context, userID, houseID string) error {
	_, err := r.Houses.GetForUser(ctx, houseID, userID)
	return err
}

func (r *Receipts) hints(ctx context.Context, houseID string) Hints {
	names, _ := r.Repo.KnownNames(ctx, houseID) // only a help: a failure reads without them
	return Hints{KnownNames: names}
}

// tidy cleans what was read, so a draft always holds fields the API accepts. Lines the AI got
// wrong (no name, a strange unit) are kept with what can be kept, for the person to fix.
func tidy(read domain.ReceiptRead) domain.ReceiptRead {
	read.MarketName = domain.CleanMarketName(read.MarketName)
	read.MarketCNPJ = domain.CleanCNPJ(read.MarketCNPJ)
	read.AccessKey = domain.CleanAccessKey(read.AccessKey)
	lines := read.Lines[:0]
	for _, l := range read.Lines {
		if len(lines) == domain.ReceiptLinesMax {
			break
		}
		if strings.TrimSpace(l.Name) == "" {
			l.Name = l.RawName
		}
		cleaned, err := l.Clean()
		if err != nil {
			l.Icon, l.Unit, l.Category = "", "", domain.CategoryOther
			if cleaned, err = l.Clean(); err != nil {
				continue
			}
		}
		cleaned.ToStock = true
		lines = append(lines, cleaned)
	}
	read.Lines = lines
	return read
}

func (r *Receipts) draft(ctx context.Context, userID, houseID string, source domain.ReceiptSource, read domain.ReceiptRead, photoKey string) (domain.ReceiptDraft, error) {
	read = tidy(read)
	if len(read.Lines) == 0 {
		return domain.ReceiptDraft{}, domain.ErrNotAReceipt
	}
	if read.AccessKey != "" {
		added, err := r.Repo.HasPurchase(ctx, houseID, read.AccessKey)
		if err != nil {
			return domain.ReceiptDraft{}, err
		}
		if added {
			return domain.ReceiptDraft{}, domain.ErrReceiptAdded
		}
	}
	d := domain.ReceiptDraft{Source: source, ReceiptRead: read, HasPhoto: photoKey != ""}
	return r.Repo.SaveDraft(ctx, houseID, d, photoKey, userID)
}

// ReadPhoto reads a receipt photo into a draft. The photo is kept until the draft is reviewed.
func (r *Receipts) ReadPhoto(ctx context.Context, userID, houseID string, jpeg []byte) (domain.ReceiptDraft, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return domain.ReceiptDraft{}, err
	}
	if len(jpeg) < 3 || len(jpeg) > domain.ReceiptPhotoMax || jpeg[0] != 0xFF || jpeg[1] != 0xD8 || jpeg[2] != 0xFF {
		return domain.ReceiptDraft{}, domain.ErrBadReceiptPhoto
	}
	if r.Reader == nil {
		return domain.ReceiptDraft{}, domain.ErrAIUnavailable
	}
	read, err := r.Reader.ReadPhoto(ctx, jpeg, r.hints(ctx, houseID))
	if err != nil {
		return domain.ReceiptDraft{}, err
	}
	key := fmt.Sprintf("houses/%s/receipts/%s.jpg", houseID, newUUID())
	if err := r.Photos.Put(ctx, key, jpeg, "image/jpeg"); err != nil {
		return domain.ReceiptDraft{}, err
	}
	d, err := r.draft(ctx, userID, houseID, domain.SourcePhoto, read, key)
	if err != nil {
		_ = r.Photos.Delete(ctx, key)
	}
	return d, err
}

// ReadNFCe fetches the receipt behind an NFC-e QR code into a draft.
func (r *Receipts) ReadNFCe(ctx context.Context, userID, houseID, qrURL string) (domain.ReceiptDraft, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return domain.ReceiptDraft{}, err
	}
	text, key, err := r.NFCe.Fetch(ctx, qrURL)
	if err != nil {
		return domain.ReceiptDraft{}, err
	}
	if key != "" {
		if added, err := r.Repo.HasPurchase(ctx, houseID, key); err != nil || added {
			if added {
				return domain.ReceiptDraft{}, domain.ErrReceiptAdded
			}
			return domain.ReceiptDraft{}, err
		}
	}
	if r.Reader == nil {
		return domain.ReceiptDraft{}, domain.ErrAIUnavailable
	}
	read, err := r.Reader.ReadText(ctx, text, r.hints(ctx, houseID))
	if err != nil {
		return domain.ReceiptDraft{}, err
	}
	if key != "" {
		read.AccessKey = key // the link's key is the exact one
	}
	return r.draft(ctx, userID, houseID, domain.SourceNFCe, read, "")
}

func (r *Receipts) Drafts(ctx context.Context, userID, houseID string) ([]domain.ReceiptDraft, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	return r.Repo.Drafts(ctx, houseID)
}

func (r *Receipts) Draft(ctx context.Context, userID, houseID, draftID string) (domain.ReceiptDraft, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return domain.ReceiptDraft{}, err
	}
	d, _, err := r.Repo.Draft(ctx, houseID, draftID)
	return d, err
}

// DraftPhotoURL is a short-lived link to a draft's photo, while it waits for review.
func (r *Receipts) DraftPhotoURL(ctx context.Context, userID, houseID, draftID string) (string, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return "", err
	}
	_, key, err := r.Repo.Draft(ctx, houseID, draftID)
	if err != nil {
		return "", err
	}
	if key == "" {
		return "", domain.ErrNotFound
	}
	return r.Photos.URL(ctx, key)
}

// Discard drops a draft and its photo.
func (r *Receipts) Discard(ctx context.Context, userID, houseID, draftID string) error {
	if err := r.member(ctx, userID, houseID); err != nil {
		return err
	}
	key, err := r.Repo.DeleteDraft(ctx, houseID, draftID)
	if err != nil {
		return err
	}
	r.forget(ctx, key)
	return nil
}

func (r *Receipts) forget(ctx context.Context, photoKey string) {
	if photoKey != "" {
		_ = r.Photos.Delete(ctx, photoKey) // a failure leaves a file the bucket's own cleanup can take
	}
}

// Review is what the person confirmed: the market's name, the date and the lines, as edited.
type Review struct {
	MarketName  string
	PurchasedAt *time.Time
	Lines       []domain.ReceiptLine
}

// Confirm turns a reviewed draft into a purchase. Lines marked ToStock go into the stock (see
// restock) and leave the shopping list (an item with the same name, or restocking the same stock
// item). The draft and its photo go.
func (r *Receipts) Confirm(ctx context.Context, userID, houseID, draftID string, review Review) (domain.Purchase, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return domain.Purchase{}, err
	}
	d, photoKey, err := r.Repo.Draft(ctx, houseID, draftID)
	if err != nil {
		return domain.Purchase{}, err
	}
	if len(review.Lines) == 0 || len(review.Lines) > domain.ReceiptLinesMax {
		return domain.Purchase{}, domain.ErrBadItem
	}
	lines := make([]domain.ReceiptLine, len(review.Lines))
	total := 0.0
	read := priceIDs(d.Lines)
	for i, l := range review.Lines {
		if lines[i], err = l.Clean(); err != nil {
			return domain.Purchase{}, err
		}
		// The barcode and generic name come from the reading, never from the app.
		lines[i].GTIN, lines[i].GenericName = read(lines[i].RawName)
		if err := checkIcon(ctx, r.Stock, houseID, lines[i].Icon); err != nil {
			return domain.Purchase{}, err
		}
		total += lines[i].TotalPrice
	}
	if d.Total != nil && len(lines) == len(d.Lines) {
		total = *d.Total // no line removed: the receipt's own total (with its discounts) stands
	}

	list, err := r.Stock.List(ctx, houseID)
	if err != nil {
		return domain.Purchase{}, err
	}
	var moves []StockMove
	var listIDs []string
	taken := map[string]bool{}
	for _, l := range lines {
		if !l.ToStock {
			continue
		}
		var move StockMove
		var linked string
		for _, li := range list {
			if !taken[li.ID] && strings.EqualFold(li.Name, l.Name) {
				linked = li.StockItemID
				taken[li.ID] = true
				listIDs = append(listIDs, li.ID)
				break
			}
		}
		if move.Update, move.New, err = restock(ctx, r.Stock, houseID, l.ItemFields, linked); err != nil {
			return domain.Purchase{}, err
		}
		if move.Update != nil {
			for _, li := range list {
				if !taken[li.ID] && li.StockItemID == move.Update.ID {
					taken[li.ID] = true
					listIDs = append(listIDs, li.ID)
				}
			}
		}
		moves = append(moves, move)
	}

	when := r.now()
	if review.PurchasedAt != nil {
		when = *review.PurchasedAt
	} else if d.PurchasedAt != nil {
		when = *d.PurchasedAt
	}
	name := domain.CleanMarketName(review.MarketName)
	if name == "" {
		name = d.MarketName
	}
	if err := r.priceKeys(ctx, houseID, lines); err != nil {
		return domain.Purchase{}, err
	}
	p := domain.Purchase{Source: d.Source, Market: domain.Market{CNPJ: d.MarketCNPJ, Name: name}, PurchasedAt: when, Total: total, ItemCount: len(lines)}
	out, err := r.Repo.ConfirmPurchase(ctx, houseID, draftID, p, d.AccessKey, lines, moves, listIDs, userID)
	if err != nil {
		return out, err
	}
	r.forget(ctx, photoKey)
	if r.Events != nil {
		r.Events.Publish(houseID, "stock")
		r.Events.Publish(houseID, "list")
		r.Events.Publish(houseID, "purchases")
	}
	return out, nil
}

// CleanExpiredDrafts drops drafts nobody reviewed within domain.DraftTTL, with their photos.
func (r *Receipts) CleanExpiredDrafts(ctx context.Context) error {
	keys, err := r.Repo.ExpiredDrafts(ctx, r.now().Add(-domain.DraftTTL))
	for _, k := range keys {
		r.forget(ctx, k)
	}
	return err
}

// Purchases and prices

func (r *Receipts) Purchases(ctx context.Context, userID, houseID string) ([]domain.Purchase, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	return r.Repo.Purchases(ctx, houseID, 200)
}

func (r *Receipts) Purchase(ctx context.Context, userID, houseID, purchaseID string) (domain.Purchase, []domain.PurchaseItem, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return domain.Purchase{}, nil, err
	}
	return r.Repo.Purchase(ctx, houseID, purchaseID)
}

func (r *Receipts) Products(ctx context.Context, userID, houseID, query string) ([]domain.ProductPrices, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	return r.Repo.Products(ctx, houseID, strings.TrimSpace(query), 100)
}

func (r *Receipts) PriceHistory(ctx context.Context, userID, houseID, name string) ([]domain.PricePoint, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	return r.Repo.PriceHistory(ctx, houseID, strings.TrimSpace(name))
}

// Spending is what the house spent in a month (the first day of it, in loc).
func (r *Receipts) Spending(ctx context.Context, userID, houseID string, month time.Time) (domain.Spending, error) {
	if err := r.member(ctx, userID, houseID); err != nil {
		return domain.Spending{}, err
	}
	from := time.Date(month.Year(), month.Month(), 1, 0, 0, 0, 0, month.Location())
	return r.Repo.Spending(ctx, houseID, from, from.AddDate(0, 1, 0))
}

// priceIDs hands out the barcode and generic name the reading gave each printed line, matched by
// the line's printed text, each reading line once.
func priceIDs(readLines []domain.ReceiptLine) func(rawName string) (gtin, generic string) {
	used := make([]bool, len(readLines))
	return func(raw string) (string, string) {
		for i, l := range readLines {
			if !used[i] && raw != "" && l.RawName == raw {
				used[i] = true
				return l.GTIN, l.GenericName
			}
		}
		return "", ""
	}
}

// priceKeys gives each line the key its prices are grouped by. A barcode already known takes
// the generic name most lines gave it, so the AI's wording doesn't split a product.
func (r *Receipts) priceKeys(ctx context.Context, houseID string, lines []domain.ReceiptLine) error {
	var gtins []string
	for _, l := range lines {
		if l.GTIN != "" {
			gtins = append(gtins, l.GTIN)
		}
	}
	known := map[string]string{}
	if len(gtins) > 0 {
		var err error
		if known, err = r.Repo.GenericNames(ctx, gtins); err != nil {
			return err
		}
	}
	for i, l := range lines {
		if name := known[l.GTIN]; l.GTIN != "" && name != "" {
			lines[i].GenericName = name
		}
		lines[i].PriceKey = domain.PriceKey(houseID, lines[i].GenericName, l.Name)
	}
	return nil
}
