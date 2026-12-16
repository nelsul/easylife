package domain

import (
	"strings"
	"time"
	"unicode/utf8"
)

// RecipeStatus is where a recipe stands with the admins. Only approved recipes are public; the
// author and the people of the author's houses always see them.
type RecipeStatus string

const (
	RecipePending  RecipeStatus = "pending"
	RecipeApproved RecipeStatus = "approved"
	RecipeDeclined RecipeStatus = "declined"
)

// Ingredient is one line of a recipe: "2 cups" of "Farinha de trigo". Optional ones don't count
// when matching the stock.
type Ingredient struct {
	Name     string
	Amount   string
	Optional bool
}

// RecipeFields is what the author writes. Servings and Minutes are 0 when not said.
type RecipeFields struct {
	Title       string
	Summary     string
	Servings    int
	Minutes     int
	Ingredients []Ingredient
	Steps       []string
}

// Recipe is a recipe with its author and where it stands. Photos are the ids, in order.
type Recipe struct {
	ID string
	RecipeFields
	Author      User
	Status      RecipeStatus
	ByAI        bool
	DeclineNote string
	Photos      []string
	CreatedAt   time.Time
	UpdatedAt   time.Time
}

const (
	RecipeTitleMax    = 80
	RecipeSummaryMax  = 300
	IngredientsMax    = 40
	IngredientNameMax = 60
	AmountMax         = 40
	StepsMax          = 30
	StepMax           = 1000
	ServingsMax       = 50
	MinutesMax        = 24 * 60
	RecipePhotosMax   = 10
	DeclineNoteMax    = 300
	// RecipePhotoMax: the apps send ~1600 px JPEGs, as for receipts.
	RecipePhotoMax = ReceiptPhotoMax
)

var (
	// ErrRecipeTitle: a recipe needs a title of 1 to RecipeTitleMax characters.
	ErrRecipeTitle = &Error{"recipe_title"}
	// ErrBadRecipe: a recipe needs at least one ingredient and one step, within the limits.
	ErrBadRecipe = &Error{"bad_recipe"}
	// ErrRecipePhotos: a recipe has at most RecipePhotosMax photos.
	ErrRecipePhotos = &Error{"recipe_photos"}
	// ErrAuthorOnly: only the recipe's author may do this.
	ErrAuthorOnly = &Error{"author_only"}
	// ErrAdminOnly: only recipe admins may do this.
	ErrAdminOnly = &Error{"admin_only"}
	// ErrRecipeAI: the AI couldn't write a recipe now.
	ErrRecipeAI = &Error{"recipe_ai_unavailable"}
	// ErrEmptyStock: the AI needs something in the stock to cook with.
	ErrEmptyStock = &Error{"empty_stock"}
)

func tidy(s string) string { return strings.Join(strings.Fields(s), " ") }

// Clean trims the fields, drops empty ingredients and steps, and checks the limits.
func (f *RecipeFields) Clean() error {
	f.Title = tidy(f.Title)
	f.Summary = strings.TrimSpace(f.Summary)
	if f.Title == "" || utf8.RuneCountInString(f.Title) > RecipeTitleMax {
		return ErrRecipeTitle
	}
	if utf8.RuneCountInString(f.Summary) > RecipeSummaryMax || f.Servings < 0 || f.Servings > ServingsMax || f.Minutes < 0 || f.Minutes > MinutesMax {
		return ErrBadRecipe
	}
	ingredients := f.Ingredients[:0:0]
	for _, in := range f.Ingredients {
		in.Name, in.Amount = tidy(in.Name), tidy(in.Amount)
		if in.Name == "" {
			continue
		}
		if utf8.RuneCountInString(in.Name) > IngredientNameMax || utf8.RuneCountInString(in.Amount) > AmountMax {
			return ErrBadRecipe
		}
		ingredients = append(ingredients, in)
	}
	steps := f.Steps[:0:0]
	for _, s := range f.Steps {
		if s = strings.TrimSpace(s); s != "" {
			if utf8.RuneCountInString(s) > StepMax {
				return ErrBadRecipe
			}
			steps = append(steps, s)
		}
	}
	if len(ingredients) == 0 || len(ingredients) > IngredientsMax || len(steps) == 0 || len(steps) > StepsMax {
		return ErrBadRecipe
	}
	f.Ingredients, f.Steps = ingredients, steps
	return nil
}

// RecipeMatch is how a recipe fits a house's stock: the ingredients it has and the ones it lacks
// (optional ones are in neither).
type RecipeMatch struct {
	Have, Missing []string
}

// staples are taken to be in every kitchen, so they never show as missing.
var staples = map[string]bool{"agua": true, "sal": true, "water": true, "salt": true}

// Match compares a recipe's ingredients with the names in a house's stock.
func Match(ingredients []Ingredient, stock []string) RecipeMatch {
	var keys []string
	for _, name := range stock {
		if k := matchKey(name); k != "" {
			keys = append(keys, k)
		}
	}
	var m RecipeMatch
	for _, in := range ingredients {
		key := matchKey(in.Name)
		if in.Optional || staples[key] {
			continue
		}
		found := false
		for _, k := range keys {
			if containsWords(k, key) || containsWords(key, k) {
				found = true
				break
			}
		}
		if found {
			m.Have = append(m.Have, in.Name)
		} else {
			m.Missing = append(m.Missing, in.Name)
		}
	}
	return m
}

// matchKey is a name lowercased, without accents and plural s: "Ovos Caipiras" → "ovo caipira".
func matchKey(name string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(name) {
		if plain, ok := accents[r]; ok {
			r = plain
		}
		if r >= 'a' && r <= 'z' || r >= '0' && r <= '9' {
			b.WriteRune(r)
		} else {
			b.WriteRune(' ')
		}
	}
	words := strings.Fields(b.String())
	for i, w := range words {
		if len(w) > 3 && strings.HasSuffix(w, "s") {
			words[i] = strings.TrimSuffix(w, "s")
		}
	}
	return strings.Join(words, " ")
}

var accents = map[rune]rune{'á': 'a', 'à': 'a', 'â': 'a', 'ã': 'a', 'ä': 'a', 'é': 'e', 'ê': 'e', 'è': 'e', 'ë': 'e',
	'í': 'i', 'î': 'i', 'ì': 'i', 'ï': 'i', 'ó': 'o', 'ô': 'o', 'õ': 'o', 'ò': 'o', 'ö': 'o', 'ú': 'u', 'û': 'u', 'ù': 'u', 'ü': 'u', 'ç': 'c', 'ñ': 'n'}

// containsWords tells whether part appears in whole as whole words.
func containsWords(whole, part string) bool {
	return part != "" && strings.Contains(" "+whole+" ", " "+part+" ")
}
