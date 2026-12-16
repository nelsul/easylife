package domain

import (
	"os"
	"strings"
	"testing"
	"time"
)

func ptr(f float64) *float64 { return &f }

func TestItemFieldsClean(t *testing.T) {
	ok := []ItemFields{
		{Name: "  Leite   integral ", Category: CategoryDairy, Icon: "icon:milk", Quantity: ptr(2), Unit: "l"},
		{Name: "Sabão", Icon: "emoji:🧼"},
		{Name: "Bolo", Icon: "emoji:👨‍👩‍👧"},
		{Name: "Bolo", Icon: "emoji:🇧🇷"},
		{Name: "Pão", Icon: "photo:0b0c7e2a-6d1f-4c3b-9f0e-1a2b3c4d5e6f"},
	}
	for _, f := range ok {
		got, err := f.Clean()
		if err != nil {
			t.Errorf("%+v: %v", f, err)
		}
		if got.Category == "" {
			t.Errorf("%+v: no category", got)
		}
	}
	if got, _ := ok[0].Clean(); got.Name != "Leite integral" {
		t.Errorf("name not tidied: %q", got.Name)
	}
	bad := []ItemFields{
		{Name: "   "},
		{Name: "x", Category: "toys"},
		{Name: "x", Icon: "emoji:abc"},
		{Name: "x", Icon: "icon:../etc"},
		{Name: "x", Icon: "http://example.test/a.png"},
		{Name: "x", Quantity: ptr(-1)},
		{Name: "x", Unit: "ton"},
	}
	for _, f := range bad {
		if _, err := f.Clean(); err == nil {
			t.Errorf("%+v: accepted", f)
		}
	}
}

func TestLowAndExpiring(t *testing.T) {
	today := time.Date(2026, 12, 15, 12, 0, 0, 0, time.UTC) // 9:00 in São Paulo
	in := func(days int) *time.Time { d := today.AddDate(0, 0, days); return &d }

	if (StockItem{ItemFields: ItemFields{Quantity: ptr(1)}, MinQuantity: ptr(2)}).Low() != true {
		t.Error("below the minimum is low")
	}
	if (StockItem{ItemFields: ItemFields{Quantity: ptr(2)}, MinQuantity: ptr(2)}).Low() {
		t.Error("at the minimum is not low")
	}
	if !(StockItem{MarkedLow: true}).Low() {
		t.Error("marked by hand is low")
	}
	if (StockItem{MinQuantity: ptr(2)}).Low() {
		t.Error("no quantity, no minimum check")
	}

	for _, tc := range []struct {
		expires *time.Time
		want    bool
	}{{nil, false}, {in(-1), true}, {in(0), true}, {in(3), true}, {in(4), false}} {
		if got := (StockItem{ExpiresOn: tc.expires}).Expiring(today, 3); got != tc.want {
			t.Errorf("expires %v: %v", tc.expires, got)
		}
	}
}

// The icon names the API offers the AI are the files in design/icons.
func TestFoodIconsMatchTheDesignFolder(t *testing.T) {
	entries, err := os.ReadDir("../../../design/icons")
	if err != nil {
		t.Skip("design/icons not found:", err)
	}
	files := map[string]bool{}
	for _, e := range entries {
		if name, ok := strings.CutSuffix(e.Name(), ".svg"); ok {
			files[name] = true
		}
	}
	listed := map[string]bool{}
	for _, n := range FoodIcons {
		listed[n] = true
		if !files[n] {
			t.Errorf("%s is in FoodIcons but not in design/icons", n)
		}
	}
	for n := range files {
		if !listed[n] {
			t.Errorf("design/icons/%s.svg is missing from FoodIcons", n)
		}
	}
}
