package domain

import (
	"regexp"
	"strings"
	"time"
	"unicode/utf8"
)

// Category groups stock and list items, like the aisles of a market.
type Category string

const (
	CategoryProduce  Category = "produce"    // fruit and vegetables
	CategoryDairy    Category = "dairy_eggs" // milk, cheese, eggs
	CategoryMeat     Category = "meat_fish"  // meat, chicken, fish
	CategoryPantry   Category = "pantry"     // rice, beans, pasta, coffee...
	CategoryDrinks   Category = "drinks"     // water, juice...
	CategoryCleaning Category = "cleaning"   // detergent, sponges...
	CategoryHygiene  Category = "hygiene"    // soap, toothpaste...
	CategoryOther    Category = "other"
)

var categories = map[Category]bool{
	CategoryProduce: true, CategoryDairy: true, CategoryMeat: true, CategoryPantry: true,
	CategoryDrinks: true, CategoryCleaning: true, CategoryHygiene: true, CategoryOther: true,
}

// Unit is how an item's quantity is counted.
type Unit string

var units = map[Unit]bool{
	"un": true, "g": true, "kg": true, "ml": true, "l": true,
	"pack": true, "box": true, "dozen": true, "can": true, "bottle": true,
}

// LocationKind tells a house's built-in places from the ones people create.
type LocationKind string

const (
	LocationFridge  LocationKind = "fridge"
	LocationFreezer LocationKind = "freezer"
	LocationPantry  LocationKind = "pantry"
	LocationCustom  LocationKind = "custom"
)

// Location is where items are kept. Every house starts with a fridge, a freezer and a pantry
// (named by the apps, in the person's language); people add their own, with a name.
type Location struct {
	ID   string
	Kind LocationKind
	Name string // only for LocationCustom
}

// ItemFields are what people type for a stock or list item. Every field but the name is optional.
type ItemFields struct {
	Name     string
	Category Category
	// Icon is "icon:<name>" (one of the app's food icons), "emoji:<emoji>" or "photo:<id>" (a
	// picture the person took, stored by the API); empty for none.
	Icon     string
	Quantity *float64
	Unit     Unit
}

// StockItem is something the house has.
type StockItem struct {
	ID string
	ItemFields
	LocationID  string // empty: nowhere in particular
	ExpiresOn   *time.Time
	MinQuantity *float64
	// MarkedLow is set by hand ("we're running out"), apart from MinQuantity.
	MarkedLow bool
	UpdatedAt time.Time
}

// Low tells whether the item is running low: marked by hand, or below its minimum.
func (s StockItem) Low() bool {
	return s.MarkedLow || (s.MinQuantity != nil && s.Quantity != nil && *s.Quantity < *s.MinQuantity)
}

// Expiring tells whether the item expires within days of now's date in Brazil (or already did).
// Dates are compared as calendar days: an item expiring tomorrow isn't expiring today in the
// evening, when it's already tomorrow in UTC.
func (s StockItem) Expiring(now time.Time, days int) bool {
	if s.ExpiresOn == nil {
		return false
	}
	y, m, d := s.ExpiresOn.Date()
	return !time.Date(y, m, d, 0, 0, 0, 0, time.UTC).After(DateOf(now).AddDate(0, 0, days))
}

// Brazil is the clock days follow: the houses are in Brazil, on São Paulo's time.
var Brazil = func() *time.Location {
	if loc, err := time.LoadLocation("America/Sao_Paulo"); err == nil {
		return loc
	}
	return time.FixedZone("-03", -3*60*60)
}()

// DateOf is t's calendar day in Brazil, at midnight UTC (how dates come from the database).
func DateOf(t time.Time) time.Time {
	y, m, d := t.In(Brazil).Date()
	return time.Date(y, m, d, 0, 0, 0, 0, time.UTC)
}

// ListItem is something to buy.
type ListItem struct {
	ID string
	ItemFields
	InCart bool
	// StockItemID links the item to the stock item it restocks, when there is one.
	StockItemID string
	AddedBy     User
	CreatedAt   time.Time
}

// Limits on what people type.
const (
	ItemNameMax     = 80
	LocationNameMax = 40
	ExpiringDaysMax = 30
	quantityMax     = 1_000_000
)

var (
	iconRe  = regexp.MustCompile(`^icon:[a-z0-9_]{1,40}$`)
	photoRe = regexp.MustCompile(`^photo:[0-9a-f-]{36}$`)
)

// validIcon checks an icon value. An emoji is at most a few characters (a flag, a skin tone or a
// joined family are several code points) with no letters or digits of a written language.
func validIcon(icon string) bool {
	switch {
	case icon == "", iconRe.MatchString(icon), photoRe.MatchString(icon):
		return true
	case strings.HasPrefix(icon, "emoji:"):
		e := strings.TrimPrefix(icon, "emoji:")
		n := utf8.RuneCountInString(e)
		if n == 0 || n > 10 || len(e) > 40 {
			return false
		}
		for _, r := range e {
			if r < 0x2000 && r != 0x00A9 && r != 0x00AE { // emoji live above the General Punctuation block
				return false
			}
		}
		return true
	}
	return false
}

// Clean checks and tidies what people typed for an item.
func (f ItemFields) Clean() (ItemFields, error) {
	f.Name = strings.Join(strings.Fields(f.Name), " ")
	if n := utf8.RuneCountInString(f.Name); n == 0 || n > ItemNameMax {
		return f, ErrItemName
	}
	if f.Category == "" {
		f.Category = CategoryOther
	}
	if !categories[f.Category] || !validIcon(f.Icon) {
		return f, ErrBadItem
	}
	if f.Quantity != nil && (*f.Quantity < 0 || *f.Quantity > quantityMax) {
		return f, ErrBadItem
	}
	if f.Unit != "" && !units[f.Unit] {
		return f, ErrBadItem
	}
	return f, nil
}

// Clean checks a stock item's own fields as well as the common ones.
func (s StockItem) Clean() (StockItem, error) {
	f, err := s.ItemFields.Clean()
	if err != nil {
		return s, err
	}
	s.ItemFields = f
	if s.MinQuantity != nil && (*s.MinQuantity < 0 || *s.MinQuantity > quantityMax) {
		return s, ErrBadItem
	}
	return s, nil
}

// CleanLocationName trims a place's name and checks its length.
func CleanLocationName(name string) (string, error) {
	name = strings.Join(strings.Fields(name), " ")
	if n := utf8.RuneCountInString(name); n == 0 || n > LocationNameMax {
		return "", ErrLocationName
	}
	return name, nil
}

var (
	// ErrItemName: an item needs a name of 1 to ItemNameMax characters.
	ErrItemName = &Error{"item_name"}
	// ErrBadItem: a category, unit, icon or number the API doesn't take.
	ErrBadItem = &Error{"bad_item"}
	// ErrLocationName: a place needs a name of 1 to LocationNameMax characters.
	ErrLocationName = &Error{"location_name"}
	// ErrBuiltInLocation: the fridge, freezer and pantry can't be renamed or deleted.
	ErrBuiltInLocation = &Error{"built_in_location"}
	// ErrExpiringDays: the warning before expiry is 0 to ExpiringDaysMax days.
	ErrExpiringDays = &Error{"expiring_days"}
	// ErrBadPhoto: a photo must be a JPEG of at most 1 MiB.
	ErrBadPhoto = &Error{"bad_photo"}
)

// FoodIcons are the app's food icon names (design/icons/<name>.svg), which "icon:<name>" refers
// to. A test keeps this list and the folder the same.
var FoodIcons = []string{
	"tomato", "banana", "apple", "orange", "lime", "carrot", "lettuce", "onion", "garlic", "potato", "avocado", "strawberry",
	"milk", "eggs", "cheese", "yogurt", "butter", "chicken", "beef", "fish",
	"rice", "beans", "pasta", "bread", "coffee", "sugar", "oil", "flour", "water", "juice",
	"detergent", "sponge", "toilet_paper", "soap", "toothpaste", "box",
	// Added in the second batch.
	"grape", "pineapple", "watermelon", "mango", "papaya", "bell_pepper", "cucumber", "corn",
	"broccoli", "pumpkin", "cassava", "cream", "condensed_milk", "pork", "sausage", "ham",
	"shrimp", "cookies", "chocolate", "tomato_sauce", "salt", "tea", "honey", "cereal",
	"soda", "beer", "wine", "bleach", "laundry", "trash_bags", "shampoo", "toothbrush",
	"diapers",
}

// StockSuggestion is an item the AI saw in a photo of the fridge, the pantry or the groceries,
// for the person to pick before anything is added.
type StockSuggestion struct {
	ItemFields
	// Location is where it seems to be (fridge, freezer, pantry), or empty when the photo doesn't say.
	Location LocationKind
}

// SuggestionsMax is the most items taken from one photo.
const SuggestionsMax = 60

// ErrNothingSeen: no grocery or household item was found in the photo.
var ErrNothingSeen = &Error{"nothing_seen"}
