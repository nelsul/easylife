package usecase

import (
	"context"
	"crypto/rand"
	"fmt"
	"strings"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// Stock is a house's places, its stock and its shopping list. Every member may change them;
// each change is announced to the house (Events), so open apps reload at once.
type Stock struct {
	Houses HouseRepository
	Repo   StockRepository
	Events Events
	Photos PhotoStore
	// Images turns uploaded photos into what's stored.
	Images ImageProcessor
	// Reader finds items in photos; nil when no AI is set up.
	Reader StockPhotoReader
	// Notify tells the house about expiring items; nil tells nobody.
	Notify Notifier
	// Now is the clock; tests replace it.
	Now func() time.Time
}

func (s *Stock) now() time.Time {
	if s.Now != nil {
		return s.Now()
	}
	return time.Now()
}

// member checks userID is in the house, and answers the house as they see it.
func (s *Stock) member(ctx context.Context, userID, houseID string) (domain.House, error) {
	return s.Houses.GetForUser(ctx, houseID, userID)
}

func (s *Stock) publish(houseID, topic string) {
	if s.Events != nil {
		s.Events.Publish(houseID, topic)
	}
}

// checkIcon makes sure a photo icon is one of this house's pictures.
func checkIcon(ctx context.Context, repo StockRepository, houseID, icon string) error {
	id, ok := strings.CutPrefix(icon, "photo:")
	if !ok {
		return nil
	}
	in, err := repo.PhotoInHouse(ctx, houseID, id)
	if err != nil {
		return err
	}
	if !in {
		return domain.ErrBadItem
	}
	return nil
}

// Places

func (s *Stock) Locations(ctx context.Context, userID, houseID string) ([]domain.Location, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	return s.Repo.Locations(ctx, houseID)
}

func (s *Stock) AddLocation(ctx context.Context, userID, houseID, name string) (domain.Location, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return domain.Location{}, err
	}
	name, err := domain.CleanLocationName(name)
	if err != nil {
		return domain.Location{}, err
	}
	loc, err := s.Repo.AddLocation(ctx, houseID, name)
	if err == nil {
		s.publish(houseID, "stock")
	}
	return loc, err
}

func (s *Stock) customLocation(ctx context.Context, userID, houseID, locationID string) error {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return err
	}
	loc, err := s.Repo.Location(ctx, houseID, locationID)
	if err != nil {
		return err
	}
	if loc.Kind != domain.LocationCustom {
		return domain.ErrBuiltInLocation
	}
	return nil
}

func (s *Stock) RenameLocation(ctx context.Context, userID, houseID, locationID, name string) error {
	if err := s.customLocation(ctx, userID, houseID, locationID); err != nil {
		return err
	}
	name, err := domain.CleanLocationName(name)
	if err != nil {
		return err
	}
	if err := s.Repo.RenameLocation(ctx, houseID, locationID, name); err != nil {
		return err
	}
	s.publish(houseID, "stock")
	return nil
}

func (s *Stock) DeleteLocation(ctx context.Context, userID, houseID, locationID string) error {
	if err := s.customLocation(ctx, userID, houseID, locationID); err != nil {
		return err
	}
	if err := s.Repo.DeleteLocation(ctx, houseID, locationID); err != nil {
		return err
	}
	s.publish(houseID, "stock")
	return nil
}

// Stock

// StockView is the house's stock with what the apps highlight: running low, expiring.
type StockView struct {
	Items        []domain.StockItem
	ExpiringDays int
	Today        time.Time
}

func (s *Stock) Stock(ctx context.Context, userID, houseID string) (StockView, error) {
	house, err := s.member(ctx, userID, houseID)
	if err != nil {
		return StockView{}, err
	}
	items, err := s.Repo.Stock(ctx, houseID)
	return StockView{Items: items, ExpiringDays: house.ExpiringDays, Today: s.now()}, err
}

func (s *Stock) checkStock(ctx context.Context, houseID string, item domain.StockItem) (domain.StockItem, error) {
	item, err := item.Clean()
	if err != nil {
		return item, err
	}
	if err := checkIcon(ctx, s.Repo, houseID, item.Icon); err != nil {
		return item, err
	}
	if item.LocationID != "" {
		if _, err := s.Repo.Location(ctx, houseID, item.LocationID); err != nil {
			return item, domain.ErrBadItem
		}
	}
	return item, nil
}

func (s *Stock) AddStock(ctx context.Context, userID, houseID string, item domain.StockItem) (domain.StockItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return item, err
	}
	item, err := s.checkStock(ctx, houseID, item)
	if err != nil {
		return item, err
	}
	out, err := s.Repo.AddStock(ctx, houseID, item, userID)
	if err == nil {
		s.publish(houseID, "stock")
	}
	return out, err
}

// UpdateStock replaces a stock item's fields with item's.
func (s *Stock) UpdateStock(ctx context.Context, userID, houseID string, item domain.StockItem) (domain.StockItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return item, err
	}
	if _, err := s.Repo.StockItem(ctx, houseID, item.ID); err != nil {
		return item, err
	}
	item, err := s.checkStock(ctx, houseID, item)
	if err != nil {
		return item, err
	}
	out, err := s.Repo.UpdateStock(ctx, houseID, item)
	if err != nil {
		return out, err
	}
	s.publish(houseID, "stock")
	return out, nil
}

// MarkLow marks (or unmarks) a stock item as running low by hand.
func (s *Stock) MarkLow(ctx context.Context, userID, houseID, itemID string, low bool) (domain.StockItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return domain.StockItem{}, err
	}
	item, err := s.Repo.StockItem(ctx, houseID, itemID)
	if err != nil {
		return item, err
	}
	item.MarkedLow = low
	out, err := s.Repo.UpdateStock(ctx, houseID, item)
	if err == nil {
		s.publish(houseID, "stock")
	}
	return out, err
}

func (s *Stock) DeleteStock(ctx context.Context, userID, houseID, itemID string) error {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return err
	}
	if err := s.Repo.DeleteStock(ctx, houseID, itemID); err != nil {
		return err
	}
	s.publish(houseID, "stock")
	return nil
}

// StockToList puts a stock item on the shopping list, linked to it, unless it's there already.
func (s *Stock) StockToList(ctx context.Context, userID, houseID, itemID string) (domain.ListItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return domain.ListItem{}, err
	}
	item, err := s.Repo.StockItem(ctx, houseID, itemID)
	if err != nil {
		return domain.ListItem{}, err
	}
	if on, err := s.Repo.ListItemForStock(ctx, houseID, itemID); err != nil || on != nil {
		if on != nil {
			return *on, nil
		}
		return domain.ListItem{}, err
	}
	fields := item.ItemFields
	fields.Quantity = nil // how much to buy is the shopper's call
	out, err := s.Repo.AddToList(ctx, houseID, domain.ListItem{ItemFields: fields, StockItemID: item.ID}, userID)
	if err == nil {
		s.publish(houseID, "list")
	}
	return out, err
}

// The shopping list

func (s *Stock) List(ctx context.Context, userID, houseID string) ([]domain.ListItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	return s.Repo.List(ctx, houseID)
}

func (s *Stock) checkListItem(ctx context.Context, houseID string, item domain.ListItem) (domain.ListItem, error) {
	fields, err := item.ItemFields.Clean()
	if err != nil {
		return item, err
	}
	item.ItemFields = fields
	if err := checkIcon(ctx, s.Repo, houseID, item.Icon); err != nil {
		return item, err
	}
	if item.StockItemID != "" {
		if _, err := s.Repo.StockItem(ctx, houseID, item.StockItemID); err != nil {
			return item, domain.ErrBadItem
		}
	}
	return item, nil
}

func (s *Stock) AddToList(ctx context.Context, userID, houseID string, item domain.ListItem) (domain.ListItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return item, err
	}
	item, err := s.checkListItem(ctx, houseID, item)
	if err != nil {
		return item, err
	}
	out, err := s.Repo.AddToList(ctx, houseID, item, userID)
	if err == nil {
		s.publish(houseID, "list")
	}
	return out, err
}

func (s *Stock) UpdateListItem(ctx context.Context, userID, houseID string, item domain.ListItem) (domain.ListItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return item, err
	}
	if _, err := s.Repo.ListItem(ctx, houseID, item.ID); err != nil {
		return item, err
	}
	item, err := s.checkListItem(ctx, houseID, item)
	if err != nil {
		return item, err
	}
	out, err := s.Repo.UpdateListItem(ctx, houseID, item)
	if err != nil {
		return out, err
	}
	s.publish(houseID, "list")
	return out, nil
}

func (s *Stock) SetInCart(ctx context.Context, userID, houseID, itemID string, inCart bool) error {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return err
	}
	if err := s.Repo.SetInCart(ctx, houseID, itemID, inCart); err != nil {
		return err
	}
	s.publish(houseID, "list")
	return nil
}

func (s *Stock) DeleteListItem(ctx context.Context, userID, houseID, itemID string) error {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return err
	}
	if err := s.Repo.DeleteListItem(ctx, houseID, itemID); err != nil {
		return err
	}
	s.publish(houseID, "list")
	return nil
}

// FinishShopping takes the items in the cart off the list. With toStock, each also goes into the
// stock: onto the stock item it restocks (or one with the same name), else as a new item.
// Answers how many items left the list.
func (s *Stock) FinishShopping(ctx context.Context, userID, houseID string, toStock bool) (int, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return 0, err
	}
	list, err := s.Repo.List(ctx, houseID)
	if err != nil {
		return 0, err
	}
	var moves []StockMove
	for _, li := range list {
		if !li.InCart {
			continue
		}
		move := StockMove{ListItemID: li.ID}
		if toStock {
			if move.Update, move.New, err = restock(ctx, s.Repo, houseID, li.ItemFields, li.StockItemID); err != nil {
				return 0, err
			}
		}
		moves = append(moves, move)
	}
	if len(moves) == 0 {
		return 0, nil
	}
	if err := s.Repo.FinishShopping(ctx, houseID, moves, userID); err != nil {
		return 0, err
	}
	s.publish(houseID, "list")
	if toStock {
		s.publish(houseID, "stock")
	}
	return len(moves), nil
}

// restock is what one bought item does to the stock: it goes onto the stock item it restocks
// (stockItemID), else onto one with the same name, else in as a new item. On an existing item the
// amount is added when the units match and replaced when they don't, and "running low" is cleared.
// Shared by finishing a shopping trip and confirming a receipt.
func restock(ctx context.Context, repo StockRepository, houseID string, bought domain.ItemFields, stockItemID string) (update, add *domain.StockItem, err error) {
	var target *domain.StockItem
	if stockItemID != "" {
		if item, err := repo.StockItem(ctx, houseID, stockItemID); err == nil {
			target = &item
		} else if err != domain.ErrNotFound {
			return nil, nil, err
		}
	}
	if target == nil {
		if target, err = repo.FindStock(ctx, houseID, bought.Name); err != nil {
			return nil, nil, err
		}
	}
	if target == nil {
		return nil, &domain.StockItem{ItemFields: bought}, nil
	}
	item := *target
	item.MarkedLow = false
	switch {
	case bought.Quantity == nil:
		// Bought, amount unknown: the stock keeps its number.
	case item.Quantity != nil && item.Unit == bought.Unit:
		q := *item.Quantity + *bought.Quantity
		item.Quantity = &q
	default:
		item.Quantity, item.Unit = bought.Quantity, bought.Unit
	}
	return &item, nil, nil
}

// Photos
//
// Pictures are small (the apps send 512 px JPEGs) and are kept when an item changes or goes: a
// list item and the stock item it restocks share one, and an old link should keep working.

// PhotoMax is the largest picture the apps send: they shrink it to 512 px first.
const PhotoMax = 1 << 20

// AddPhoto stores a picture for the house and answers its id, for an item's icon ("photo:<id>").
func (s *Stock) AddPhoto(ctx context.Context, userID, houseID string, jpeg []byte) (string, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return "", err
	}
	if len(jpeg) == 0 || len(jpeg) > PhotoMax || len(jpeg) < 3 || jpeg[0] != 0xFF || jpeg[1] != 0xD8 || jpeg[2] != 0xFF {
		return "", domain.ErrBadPhoto
	}
	pics, err := s.Images.Fit(jpeg, ItemPhotoSide)
	if err != nil {
		return "", err
	}
	id := newUUID()
	if err := s.Photos.Put(ctx, photoKey(houseID, id, ""), pics[0].Data, pics[0].ContentType); err != nil {
		return "", err
	}
	return id, s.Repo.AddPhoto(ctx, houseID, id, userID)
}

// ItemPhotoSide is an item photo's longest side, in pixels: the apps show it at most 120 pt.
const ItemPhotoSide = 512

// PhotoURL is a short-lived link to one of the house's pictures.
func (s *Stock) PhotoURL(ctx context.Context, userID, houseID, photoID string) (string, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return "", err
	}
	suffix, found, err := s.Repo.PhotoKeySuffix(ctx, houseID, photoID)
	if err != nil {
		return "", err
	}
	if !found {
		return "", domain.ErrNotFound
	}
	return s.Photos.URL(ctx, photoKey(houseID, photoID, suffix))
}

// photoKey is where an item photo is stored; suffix is ".jpg" for those stored before WebP.
func photoKey(houseID, photoID, suffix string) string {
	return fmt.Sprintf("houses/%s/photos/%s%s", houseID, photoID, suffix)
}

func newUUID() string {
	b := make([]byte, 16)
	_, _ = rand.Read(b)
	b[6] = b[6]&0x0f | 0x40
	b[8] = b[8]&0x3f | 0x80
	return fmt.Sprintf("%x-%x-%x-%x-%x", b[0:4], b[4:6], b[6:8], b[8:10], b[10:])
}

// Adding from a photo

// Suggestion is an item seen in a photo, ready to add: its place is the house's matching one,
// and InStock is the stock item with the same name, when the house already has it.
type Suggestion struct {
	Item    domain.StockItem
	InStock *domain.StockItem
}

// SuggestFromPhoto reads a photo of the fridge, the pantry or the groceries into items to add.
// Nothing is added: the person picks.
func (s *Stock) SuggestFromPhoto(ctx context.Context, userID, houseID string, jpeg []byte) ([]Suggestion, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	if len(jpeg) < 3 || len(jpeg) > domain.ReceiptPhotoMax || jpeg[0] != 0xFF || jpeg[1] != 0xD8 || jpeg[2] != 0xFF {
		return nil, domain.ErrBadReceiptPhoto
	}
	if s.Reader == nil {
		return nil, domain.ErrAIUnavailable
	}
	stock, err := s.Repo.Stock(ctx, houseID)
	if err != nil {
		return nil, err
	}
	locations, err := s.Repo.Locations(ctx, houseID)
	if err != nil {
		return nil, err
	}
	names := make([]string, 0, len(stock))
	byName := map[string]*domain.StockItem{}
	for i := range stock {
		names = append(names, stock[i].Name)
		byName[strings.ToLower(stock[i].Name)] = &stock[i]
	}
	seen, err := s.Reader.ReadStockPhoto(ctx, jpeg, Hints{KnownNames: names})
	if err != nil {
		return nil, err
	}
	out := []Suggestion{}
	taken := map[string]bool{}
	for _, sg := range seen {
		if len(out) == domain.SuggestionsMax {
			break
		}
		fields, err := sg.ItemFields.Clean()
		if err != nil {
			sg.Icon, sg.Unit, sg.Category = "", "", domain.CategoryOther
			if fields, err = sg.ItemFields.Clean(); err != nil {
				continue
			}
		}
		key := strings.ToLower(fields.Name)
		if taken[key] {
			continue // the same thing seen twice
		}
		taken[key] = true
		item := domain.StockItem{ItemFields: fields}
		for _, l := range locations {
			if sg.Location != "" && l.Kind == sg.Location {
				item.LocationID = l.ID
			}
		}
		out = append(out, Suggestion{Item: item, InStock: byName[key]})
	}
	if len(out) == 0 {
		return nil, domain.ErrNothingSeen
	}
	return out, nil
}

// AddMany adds the items the person picked, checked as AddStock does.
func (s *Stock) AddMany(ctx context.Context, userID, houseID string, items []domain.StockItem) ([]domain.StockItem, error) {
	if _, err := s.member(ctx, userID, houseID); err != nil {
		return nil, err
	}
	if len(items) == 0 || len(items) > domain.SuggestionsMax {
		return nil, domain.ErrBadItem
	}
	for i := range items {
		var err error
		if items[i], err = s.checkStock(ctx, houseID, items[i]); err != nil {
			return nil, err
		}
	}
	out := make([]domain.StockItem, 0, len(items))
	for _, it := range items {
		added, err := s.Repo.AddStock(ctx, houseID, it, userID)
		if err != nil {
			return out, err
		}
		out = append(out, added)
	}
	s.publish(houseID, "stock")
	return out, nil
}
