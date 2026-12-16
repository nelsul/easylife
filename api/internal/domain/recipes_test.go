package domain

import (
	"reflect"
	"testing"
	"time"
)

func TestMatch(t *testing.T) {
	ingredients := []Ingredient{
		{Name: "Ovos"}, {Name: "Leite"}, {Name: "Farinha de trigo"}, {Name: "Açúcar"},
		{Name: "Sal"}, {Name: "Canela", Optional: true}, {Name: "Fermento em pó"},
	}
	stock := []string{"Ovo caipira", "Leite integral", "Farinha", "Açucar refinado", "Café"}
	got := Match(ingredients, stock)
	want := RecipeMatch{Have: []string{"Ovos", "Leite", "Farinha de trigo", "Açúcar"}, Missing: []string{"Fermento em pó"}}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("%+v", got)
	}
	// Whole words only: "milho" isn't "mil", and "pão" isn't in "pão de queijo"'s favour backwards.
	if m := Match([]Ingredient{{Name: "Mil folhas"}}, []string{"Milho"}); len(m.Have) != 0 {
		t.Fatalf("partial word: %+v", m)
	}
}

func TestRecipeClean(t *testing.T) {
	f := RecipeFields{Title: "  Bolo  de   cenoura ", Ingredients: []Ingredient{{Name: " Cenoura ", Amount: "3"}, {Name: " "}}, Steps: []string{"Bata tudo.", "  "}}
	if err := f.Clean(); err != nil || f.Title != "Bolo de cenoura" || len(f.Ingredients) != 1 || len(f.Steps) != 1 {
		t.Fatalf("%v %+v", err, f)
	}
	if err := (&RecipeFields{Title: "x", Steps: []string{"y"}}).Clean(); err != ErrBadRecipe {
		t.Fatalf("no ingredients: %v", err)
	}
	if err := (&RecipeFields{Ingredients: []Ingredient{{Name: "x"}}, Steps: []string{"y"}}).Clean(); err != ErrRecipeTitle {
		t.Fatalf("no title: %v", err)
	}
}

func TestExpiringByBrazilsCalendar(t *testing.T) {
	tomorrow := time.Date(2026, 12, 16, 0, 0, 0, 0, time.UTC)
	item := StockItem{ExpiresOn: &tomorrow}
	// 21:30 in São Paulo on the 15th is already the 16th in UTC: still a day to go.
	evening := time.Date(2026, 12, 16, 0, 30, 0, 0, time.UTC)
	if item.Expiring(evening, 0) || !item.Expiring(evening, 1) {
		t.Fatal("expiring by UTC's date")
	}
	if item.Expiring(evening.Add(24*time.Hour), -1) || !item.Expiring(evening.Add(48*time.Hour), -1) {
		t.Fatal("expired only once its day has passed")
	}
}
