// Package usecase holds one type per area of the app, each doing the actions people ask for.
// It declares the ports (interfaces) it needs; the adapters implement them, so an outside
// service (the account service, the database, later the AI provider) can be replaced without
// touching the rules.
package usecase

import (
	"context"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// AccountDirectory asks the shared account service whose session a token is.
type AccountDirectory interface {
	// Session returns the account behind a session token, or nil when there is none.
	Session(ctx context.Context, token string) (*domain.Account, error)
	// Forget drops what is cached for a session, after a logout or a profile change.
	Forget(token string)
	// ByID is one account, or nil when there is none.
	ByID(ctx context.Context, accountID string) (*domain.Account, error)
	// Friends is everyone the account is friends with.
	Friends(ctx context.Context, accountID string) ([]domain.Account, error)
	// AreFriends tells whether two accounts are friends.
	AreFriends(ctx context.Context, a, b string) (bool, error)
}

// UserRepository keeps the local copy of each account.
type UserRepository interface {
	// Link returns the local user of an account, creating or refreshing it.
	Link(ctx context.Context, acc domain.Account) (domain.User, error)
}

// HouseRepository stores houses and who is in them.
type HouseRepository interface {
	// Create makes a house with ownerID as its owner.
	Create(ctx context.Context, name, ownerID string) (domain.House, error)
	// ListForUser is every house userID is in, oldest first.
	ListForUser(ctx context.Context, userID string) ([]domain.House, error)
	// GetForUser is one house as userID sees it, or domain.ErrNotFound when they aren't in it.
	GetForUser(ctx context.Context, houseID, userID string) (domain.House, error)
	Rename(ctx context.Context, houseID, name string) error
	SetExpiringDays(ctx context.Context, houseID string, days int) error
	Delete(ctx context.Context, houseID string) error
	// Members is everyone in a house, the owner first.
	Members(ctx context.Context, houseID string) ([]domain.Member, error)
	// RemoveMember takes userID out of a house, or answers domain.ErrNotFound.
	RemoveMember(ctx context.Context, houseID, userID string) error
}

// JoinRepository stores invites, join requests and each house's link.
type JoinRepository interface {
	// State is where userID stands with houseID.
	State(ctx context.Context, houseID, userID string) (domain.JoinState, error)
	Invite(ctx context.Context, houseID, userID, invitedBy string) error
	// DeleteInvite and DeleteRequest answer domain.ErrNotFound when there was none.
	DeleteInvite(ctx context.Context, houseID, userID string) error
	Request(ctx context.Context, houseID, userID string) error
	DeleteRequest(ctx context.Context, houseID, userID string) error
	// AddMember makes userID a member and clears their invite and request.
	AddMember(ctx context.Context, houseID, userID string) error
	// Waiting is the house's unanswered invites and requests, oldest first.
	Waiting(ctx context.Context, houseID string) (invites, requests []domain.Waiting, err error)
	// InvitesFor is every unanswered invite userID has, newest first.
	InvitesFor(ctx context.Context, userID string) ([]domain.Invite, error)
	// States is where each account stands with houseID, by account id; missing ones are JoinNone.
	States(ctx context.Context, houseID string, accountIDs []string) (map[string]domain.JoinState, error)
	// Card is what someone outside the house may see of it.
	Card(ctx context.Context, houseID string) (domain.HouseCard, error)
	// SetLink replaces the house's link.
	SetLink(ctx context.Context, houseID string, link domain.Link, createdBy string) error
	// LinkOf is the house's link, or nil when it has none.
	LinkOf(ctx context.Context, houseID string) (*domain.Link, error)
	DeleteLink(ctx context.Context, houseID string) error
	// HouseByCode finds the house of a link code (expired or not), or domain.ErrNotFound.
	HouseByCode(ctx context.Context, code string) (string, domain.Link, error)
}

// Events tells the apps that have a house open that something in it changed, so they reload
// that part at once (the shopping list is used by two people in the same market).
type Events interface {
	// Publish announces a change to topic ("stock", "list" or "house") in a house.
	Publish(houseID, topic string)
}

// PhotoStore keeps the pictures people take (an item's own photo), in an S3 bucket.
type PhotoStore interface {
	Put(ctx context.Context, key string, data []byte, contentType string) error
	// URL is a short-lived link to read a picture.
	URL(ctx context.Context, key string) (string, error)
	Delete(ctx context.Context, key string) error
}

// StockMove is what finishing a shopping trip does to one item in the cart: update a stock item
// or add a new one. Either may be nil when the item only leaves the list.
type StockMove struct {
	ListItemID string
	Update     *domain.StockItem
	New        *domain.StockItem
}

// StockRepository stores a house's places, stock and shopping list. Every method is scoped to
// houseID, and answers domain.ErrNotFound for ids of another house.
type StockRepository interface {
	Locations(ctx context.Context, houseID string) ([]domain.Location, error)
	AddLocation(ctx context.Context, houseID, name string) (domain.Location, error)
	Location(ctx context.Context, houseID, locationID string) (domain.Location, error)
	RenameLocation(ctx context.Context, houseID, locationID, name string) error
	// DeleteLocation removes a place; its items stay, in no place.
	DeleteLocation(ctx context.Context, houseID, locationID string) error

	Stock(ctx context.Context, houseID string) ([]domain.StockItem, error)
	StockItem(ctx context.Context, houseID, itemID string) (domain.StockItem, error)
	// FindStock is the stock item with this name (ignoring case), or nil.
	FindStock(ctx context.Context, houseID, name string) (*domain.StockItem, error)
	AddStock(ctx context.Context, houseID string, item domain.StockItem, by string) (domain.StockItem, error)
	UpdateStock(ctx context.Context, houseID string, item domain.StockItem) (domain.StockItem, error)
	DeleteStock(ctx context.Context, houseID, itemID string) error
	// ClaimExpiring returns, across every house, the items that expire from today to the house's
	// expiring days and weren't told about for this date yet, and marks them told, soonest first.
	ClaimExpiring(ctx context.Context, today time.Time) ([]domain.ExpiringItem, error)

	List(ctx context.Context, houseID string) ([]domain.ListItem, error)
	ListItem(ctx context.Context, houseID, itemID string) (domain.ListItem, error)
	// ListItemForStock is the list item that restocks a stock item, or nil.
	ListItemForStock(ctx context.Context, houseID, stockItemID string) (*domain.ListItem, error)
	AddToList(ctx context.Context, houseID string, item domain.ListItem, by string) (domain.ListItem, error)
	UpdateListItem(ctx context.Context, houseID string, item domain.ListItem) (domain.ListItem, error)
	SetInCart(ctx context.Context, houseID, itemID string, inCart bool) error
	DeleteListItem(ctx context.Context, houseID, itemID string) error
	// FinishShopping applies the moves and takes their items off the list, all or nothing.
	FinishShopping(ctx context.Context, houseID string, moves []StockMove, by string) error

	// AddPhoto records a picture stored for a house; PhotoInHouse checks one belongs to it.
	AddPhoto(ctx context.Context, houseID, photoID, by string) error
	PhotoInHouse(ctx context.Context, houseID, photoID string) (bool, error)
	// PhotoKeySuffix is the end of the photo's storage key: ".jpg" for the JPEGs stored before
	// WebP, "" after; found is false when the house has no such photo.
	PhotoKeySuffix(ctx context.Context, houseID, photoID string) (suffix string, found bool, err error)
}

// Hints help the AI name items the way the house already does ("Leite integral", not
// "LEITE INT 1L"), so the price history keeps one name per product.
type Hints struct {
	KnownNames []string
}

// ReceiptReader reads receipts with AI. Gemini today; only its adapter knows that.
type ReceiptReader interface {
	// ReadPhoto reads a photo of a printed receipt.
	ReadPhoto(ctx context.Context, jpeg []byte, hints Hints) (domain.ReceiptRead, error)
	// ReadText structures a receipt's text (the SEFAZ page of an NFC-e): the data is exact, the
	// AI only sorts it into fields and names the items.
	ReadText(ctx context.Context, text string, hints Hints) (domain.ReceiptRead, error)
}

// NFCeFetcher fetches the receipt behind an NFC-e QR code from the state's SEFAZ site.
type NFCeFetcher interface {
	// Fetch answers the page's text and the receipt's access key, domain.ErrNFCeState for a
	// state (or a link) it doesn't read, or domain.ErrNFCeUnavailable when the site fails.
	Fetch(ctx context.Context, qrURL string) (text, accessKey string, err error)
}

// ReceiptRepository stores receipt drafts, purchases and what the price history is made of.
type ReceiptRepository interface {
	// SaveDraft stores a new draft; photoKey is where its photo is, or empty.
	SaveDraft(ctx context.Context, houseID string, d domain.ReceiptDraft, photoKey, by string) (domain.ReceiptDraft, error)
	Draft(ctx context.Context, houseID, draftID string) (domain.ReceiptDraft, string, error)
	Drafts(ctx context.Context, houseID string) ([]domain.ReceiptDraft, error)
	// DeleteDraft removes a draft and answers its photo key (empty without one).
	DeleteDraft(ctx context.Context, houseID, draftID string) (string, error)
	// ExpiredDrafts removes drafts created before t, in any house, and answers their photo keys.
	ExpiredDrafts(ctx context.Context, before time.Time) ([]string, error)

	// HasPurchase tells whether the house already has the purchase with this access key.
	HasPurchase(ctx context.Context, houseID, accessKey string) (bool, error)
	// ConfirmPurchase stores the purchase, applies the stock moves, takes listIDs off the list
	// and removes the draft, all or nothing.
	ConfirmPurchase(ctx context.Context, houseID, draftID string, p domain.Purchase, accessKey string,
		lines []domain.ReceiptLine, moves []StockMove, listIDs []string, by string) (domain.Purchase, error)
	Purchases(ctx context.Context, houseID string, limit int) ([]domain.Purchase, error)
	Purchase(ctx context.Context, houseID, purchaseID string) (domain.Purchase, []domain.PurchaseItem, error)

	// KnownNames is the names the house already uses: its stock and the products it bought.
	KnownNames(ctx context.Context, houseID string) ([]string, error)
	// GenericNames is, for each barcode, the generic name most purchase lines in any house gave
	// it, so the same product keeps one name in the price base.
	GenericNames(ctx context.Context, gtins []string) (map[string]string, error)
	// Products is what the house bought whose name contains query (all for an empty one), with
	// the latest price at each market, most recently bought first.
	Products(ctx context.Context, houseID, query string, limit int) ([]domain.ProductPrices, error)
	// PriceHistory is every price paid for a product (by name, ignoring case), newest first.
	PriceHistory(ctx context.Context, houseID, name string) ([]domain.PricePoint, error)
	Spending(ctx context.Context, houseID string, from, to time.Time) (domain.Spending, error)
}

// StockPhotoReader finds grocery and household items in a photo (the fridge, the pantry, the
// shopping on the table). Gemini today.
type StockPhotoReader interface {
	ReadStockPhoto(ctx context.Context, jpeg []byte, hints Hints) ([]domain.StockSuggestion, error)
}

// Picture is a photo ready to store: its bytes, their type, and its size in pixels.
type Picture struct {
	Data          []byte
	ContentType   string
	Width, Height int
}

// PhotoSide and ThumbSide are a shared photo's longest sides, in pixels: the full picture, and
// the thumbnail lists and status circles show.
const (
	PhotoSide = 1600
	ThumbSide = 400
)

// ImageProcessor prepares the apps' photos for storage.
type ImageProcessor interface {
	// Fit decodes the photo once and answers it fitted in each longest side asked (pixels,
	// never enlarged), re-encoded without its metadata. An undecodable photo is
	// domain.ErrBadPhoto.
	Fit(photo []byte, sides ...int) ([]Picture, error)
}
