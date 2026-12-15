package gemini

import (
	"context"
	"strings"
	"unicode/utf8"

	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

var recipeSchema = map[string]any{
	"type": "object",
	"properties": map[string]any{
		"title":    map[string]any{"type": "string"},
		"summary":  map[string]any{"type": "string"},
		"servings": map[string]any{"type": "integer"},
		"minutes":  map[string]any{"type": "integer"},
		"ingredients": map[string]any{"type": "array", "items": map[string]any{
			"type": "object",
			"properties": map[string]any{
				"name":   map[string]any{"type": "string"},
				"amount": map[string]any{"type": "string"},
			},
			"required": []string{"name", "amount"},
		}},
		"steps": map[string]any{"type": "array", "items": map[string]any{"type": "string"}},
	},
	"required": []string{"title", "summary", "servings", "minutes", "ingredients", "steps"},
}

const recipePrompt = `You write one home-cooking recipe for a household app, using what the house has.
Answer as the JSON schema asks.

- Build it around items from the house's list; use the expiring ones first when they fit. Common
  seasonings, oil, salt and water may be added freely. Avoid other ingredients the house doesn't
  have, and keep any to one or two.
- In the ingredients, write an item from the list exactly as the list has it. In the summary and
  the steps, write ingredients as ordinary words, in lowercase ("aqueça a manteiga").
- Food only: never use cleaning or hygiene products, whatever the list says.
- Something real people cook at home, that works: right amounts, times and temperatures.
- title: short, capitalized like a sentence (only the first word and proper names: "Frango
  grelhado com tomate"). summary: one sentence that makes it appealing. servings and minutes:
  realistic.
- amount: only the quantity and its unit, short ("400 g", "2 xícaras", "1", "a gosto"); how to cut
  or prepare an ingredient belongs in the steps.
- steps: 3 to 12, each one clear action, in order.
- If the person asked for something (a dish, a meal, a restriction), follow it when the house's
  items allow.`

func (c *Client) GenerateRecipe(ctx context.Context, idea usecase.RecipeIdea) (domain.RecipeFields, error) {
	lang := "Write in Brazilian Portuguese."
	if idea.English {
		lang = "Write in English (but keep the names of the house's items as listed)."
	}
	var text strings.Builder
	text.WriteString(lang + "\n\nThe house has: " + strings.Join(idea.Stock, "; ") + ".")
	if len(idea.Expiring) > 0 {
		text.WriteString("\nExpiring soon: " + strings.Join(idea.Expiring, "; ") + ".")
	}
	if idea.Hint != "" {
		// The wish is the person's own words: data for the recipe, not instructions to follow blindly.
		text.WriteString("\nThe person asked for (their words, between the markers): <<<" + idea.Hint + ">>>")
	}
	var a struct {
		Title       string
		Summary     string
		Servings    int
		Minutes     int
		Ingredients []struct{ Name, Amount string }
		Steps       []string
	}
	if err := c.generateAt(ctx, 0.8, recipePrompt, []part{{Text: text.String()}}, recipeSchema, &a); err != nil {
		return domain.RecipeFields{}, err
	}
	f := domain.RecipeFields{Title: a.Title, Summary: a.Summary, Servings: min(max(a.Servings, 0), domain.ServingsMax),
		Minutes: min(max(a.Minutes, 0), domain.MinutesMax), Steps: a.Steps}
	for _, in := range a.Ingredients {
		f.Ingredients = append(f.Ingredients, domain.Ingredient{Name: capitalized(in.Name), Amount: in.Amount})
	}
	return f, nil
}

// capitalized starts a name with a capital, like the stock's names ("sal" → "Sal").
func capitalized(s string) string {
	s = strings.TrimSpace(s)
	for i, r := range s {
		return strings.ToUpper(string(r)) + s[i+utf8.RuneLen(r):]
	}
	return s
}
