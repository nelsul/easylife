package usecase

import (
	"context"
	"fmt"
	"sort"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/nelsul/easylife/api/internal/domain"
)

// RecipeRepository keeps the recipe base and its admins.
type RecipeRepository interface {
	CreateRecipe(ctx context.Context, authorID string, f domain.RecipeFields, byAI bool) (string, error)
	// UpdateRecipe changes the text and sends the recipe back to approval.
	UpdateRecipe(ctx context.Context, id string, f domain.RecipeFields) error
	// DeleteRecipe answers the ids of the photos it had.
	DeleteRecipe(ctx context.Context, id string) ([]string, error)
	Recipe(ctx context.Context, id string) (domain.Recipe, error)
	// Visible is what viewer may see (approved, their own, and those of people who share a house
	// with them), newest first, the title containing query when it isn't empty.
	Visible(ctx context.Context, viewerID, query string, limit int) ([]domain.Recipe, error)
	SharesHouse(ctx context.Context, a, b string) (bool, error)
	Pending(ctx context.Context) ([]domain.Recipe, error)
	SetStatus(ctx context.Context, id string, status domain.RecipeStatus, reviewerID, note string) error
	// AddRecipePhoto appends a photo (refusing past RecipePhotosMax) and sends an approved recipe
	// back to approval.
	AddRecipePhoto(ctx context.Context, recipeID, photoID string) error
	DeleteRecipePhoto(ctx context.Context, recipeID, photoID string) error

	Admins(ctx context.Context) ([]domain.User, error)
	IsAdmin(ctx context.Context, userID string) (bool, error)
	AddAdmin(ctx context.Context, userID, by string) error
	RemoveAdmin(ctx context.Context, userID string) error
	UserByHandle(ctx context.Context, handle string) (domain.User, error)
}

// RecipeIdea is what the AI gets to write a recipe: the house's stock (the expiring part apart),
// the person's wish, and the language to write in.
type RecipeIdea struct {
	Stock, Expiring []string
	Hint            string
	English         bool
}

// RecipeGenerator writes a recipe (the AI).
type RecipeGenerator interface {
	GenerateRecipe(ctx context.Context, idea RecipeIdea) (domain.RecipeFields, error)
}

// Recipes is the recipe base: people write recipes (or ask the AI for one), admins approve them
// to make them public, and houses get suggestions from their stock.
type Recipes struct {
	Repo   RecipeRepository
	Houses HouseRepository
	Stock  StockRepository
	Photos PhotoStore
	Images ImageProcessor
	// AI is nil when no AI is set up.
	AI RecipeGenerator
	// ConfigAdmins are the handles that are always admins (RECIPE_ADMINS).
	ConfigAdmins []string
	// Notify tells authors about reviews; nil tells nobody.
	Notify Notifier
	Now    func() time.Time
}

// Admin is a recipe admin; Configured ones come from the configuration and can't be removed.
type Admin struct {
	User       domain.User
	Configured bool
}

// RecipeSuggestion is a recipe and how it fits the house's stock.
type RecipeSuggestion struct {
	Recipe domain.Recipe
	Match  domain.RecipeMatch
}

const (
	suggestionsMax = 50
	listMax        = 200
	// HintMax is the longest wish for an AI recipe.
	HintMax = 200
)

func (rc *Recipes) now() time.Time {
	if rc.Now != nil {
		return rc.Now()
	}
	return time.Now()
}

func (rc *Recipes) configured(u domain.User) bool {
	for _, h := range rc.ConfigAdmins {
		if u.Handle != "" && strings.EqualFold(h, u.Handle) {
			return true
		}
	}
	return false
}

// IsAdmin tells whether the person may review recipes and name admins.
func (rc *Recipes) IsAdmin(ctx context.Context, u domain.User) (bool, error) {
	if rc.configured(u) {
		return true, nil
	}
	return rc.Repo.IsAdmin(ctx, u.ID)
}

func (rc *Recipes) admin(ctx context.Context, u domain.User) error {
	ok, err := rc.IsAdmin(ctx, u)
	if err == nil && !ok {
		err = domain.ErrAdminOnly
	}
	return err
}

// CanSee: approved recipes are public; the author, the people of the author's houses and the
// admins see the rest.
func (rc *Recipes) CanSee(ctx context.Context, u domain.User, r domain.Recipe) (bool, error) {
	if r.Status == domain.RecipeApproved || r.Author.ID == u.ID {
		return true, nil
	}
	if ok, err := rc.IsAdmin(ctx, u); ok || err != nil {
		return ok, err
	}
	return rc.Repo.SharesHouse(ctx, u.ID, r.Author.ID)
}

// Get is one recipe, if the person may see it (else not found).
func (rc *Recipes) Get(ctx context.Context, u domain.User, id string) (domain.Recipe, error) {
	r, err := rc.Repo.Recipe(ctx, id)
	if err != nil {
		return r, err
	}
	ok, err := rc.CanSee(ctx, u, r)
	if err != nil {
		return r, err
	}
	if !ok {
		return domain.Recipe{}, domain.ErrNotFound
	}
	return r, nil
}

func (rc *Recipes) own(ctx context.Context, u domain.User, id string) (domain.Recipe, error) {
	r, err := rc.Get(ctx, u, id)
	if err == nil && r.Author.ID != u.ID {
		err = domain.ErrAuthorOnly
	}
	return r, err
}

// List is the recipes the person may see, the title containing query.
func (rc *Recipes) List(ctx context.Context, u domain.User, query string) ([]domain.Recipe, error) {
	return rc.Repo.Visible(ctx, u.ID, strings.TrimSpace(query), listMax)
}

// stockNames is what the house has: its stock without the expired items, and apart the items
// expiring soon.
func (rc *Recipes) stockNames(ctx context.Context, userID, houseID string) (all, expiring []string, err error) {
	house, err := rc.Houses.GetForUser(ctx, houseID, userID)
	if err != nil {
		return nil, nil, err
	}
	items, err := rc.Stock.Stock(ctx, houseID)
	if err != nil {
		return nil, nil, err
	}
	today := rc.now()
	for _, it := range items {
		if it.Expiring(today, -1) {
			continue // expired
		}
		all = append(all, it.Name)
		if it.Expiring(today, house.ExpiringDays) {
			expiring = append(expiring, it.Name)
		}
	}
	return all, expiring, nil
}

// Suggest ranks the recipes the person may see by how well they fit the house's stock: fewest
// missing first, then the most in hand. Recipes with nothing in hand are left out.
func (rc *Recipes) Suggest(ctx context.Context, u domain.User, houseID string) ([]RecipeSuggestion, error) {
	stock, _, err := rc.stockNames(ctx, u.ID, houseID)
	if err != nil {
		return nil, err
	}
	recipes, err := rc.Repo.Visible(ctx, u.ID, "", 1000)
	if err != nil {
		return nil, err
	}
	var out []RecipeSuggestion
	for _, r := range recipes {
		m := domain.Match(r.Ingredients, stock)
		if len(m.Have) > 0 {
			out = append(out, RecipeSuggestion{r, m})
		}
	}
	sort.SliceStable(out, func(i, j int) bool {
		a, b := out[i].Match, out[j].Match
		if len(a.Missing) != len(b.Missing) {
			return len(a.Missing) < len(b.Missing)
		}
		if len(a.Have) != len(b.Have) {
			return len(a.Have) > len(b.Have)
		}
		return out[i].Recipe.Title < out[j].Recipe.Title
	})
	if len(out) > suggestionsMax {
		out = out[:suggestionsMax]
	}
	return out, nil
}

// Create adds a recipe of the person's, waiting for approval.
func (rc *Recipes) Create(ctx context.Context, u domain.User, f domain.RecipeFields) (domain.Recipe, error) {
	if err := f.Clean(); err != nil {
		return domain.Recipe{}, err
	}
	id, err := rc.Repo.CreateRecipe(ctx, u.ID, f, false)
	if err != nil {
		return domain.Recipe{}, err
	}
	return rc.Repo.Recipe(ctx, id)
}

// Update changes the author's recipe; it goes back to approval.
func (rc *Recipes) Update(ctx context.Context, u domain.User, id string, f domain.RecipeFields) (domain.Recipe, error) {
	if _, err := rc.own(ctx, u, id); err != nil {
		return domain.Recipe{}, err
	}
	if err := f.Clean(); err != nil {
		return domain.Recipe{}, err
	}
	if err := rc.Repo.UpdateRecipe(ctx, id, f); err != nil {
		return domain.Recipe{}, err
	}
	return rc.Repo.Recipe(ctx, id)
}

// Delete removes a recipe and its photos: its author or an admin.
func (rc *Recipes) Delete(ctx context.Context, u domain.User, id string) error {
	r, err := rc.Get(ctx, u, id)
	if err != nil {
		return err
	}
	if r.Author.ID != u.ID {
		if err := rc.admin(ctx, u); err != nil {
			return err
		}
	}
	photos, err := rc.Repo.DeleteRecipe(ctx, id)
	if err != nil {
		return err
	}
	for _, p := range photos {
		rc.forget(ctx, id, p) // a leftover picture is unreachable anyway
	}
	return nil
}

// AddPhoto adds a picture to the author's recipe; an approved recipe goes back to approval.
func (rc *Recipes) AddPhoto(ctx context.Context, u domain.User, id string, jpeg []byte) (domain.Recipe, error) {
	r, err := rc.own(ctx, u, id)
	if err != nil {
		return r, err
	}
	if len(jpeg) < 3 || len(jpeg) > domain.RecipePhotoMax || jpeg[0] != 0xFF || jpeg[1] != 0xD8 || jpeg[2] != 0xFF {
		return r, domain.ErrBadReceiptPhoto
	}
	if len(r.Photos) >= domain.RecipePhotosMax {
		return r, domain.ErrRecipePhotos
	}
	pics, err := rc.Images.Fit(jpeg, PhotoSide, ThumbSide)
	if err != nil {
		return r, err
	}
	photoID := newUUID()
	for i, thumb := range []bool{false, true} {
		if err := rc.Photos.Put(ctx, recipePhotoKey(id, photoID, thumb), pics[i].Data, pics[i].ContentType); err != nil {
			rc.forget(ctx, id, photoID)
			return r, err
		}
	}
	if err := rc.Repo.AddRecipePhoto(ctx, id, photoID); err != nil {
		rc.forget(ctx, id, photoID)
		return r, err
	}
	return rc.Repo.Recipe(ctx, id)
}

// DeletePhoto takes a picture off the author's recipe.
func (rc *Recipes) DeletePhoto(ctx context.Context, u domain.User, id, photoID string) error {
	if _, err := rc.own(ctx, u, id); err != nil {
		return err
	}
	if err := rc.Repo.DeleteRecipePhoto(ctx, id, photoID); err != nil {
		return err
	}
	rc.forget(ctx, id, photoID)
	return nil
}

// PhotoURL is a short-lived link to a picture (or its thumbnail) of a recipe the person may see.
func (rc *Recipes) PhotoURL(ctx context.Context, u domain.User, id, photoID string, thumb bool) (string, error) {
	r, err := rc.Get(ctx, u, id)
	if err != nil {
		return "", err
	}
	for _, p := range r.Photos {
		if p == photoID {
			return rc.Photos.URL(ctx, recipePhotoKey(id, photoID, thumb))
		}
	}
	return "", domain.ErrNotFound
}

func recipePhotoKey(recipeID, photoID string, thumb bool) string {
	if thumb {
		return fmt.Sprintf("recipes/%s/%s/thumb", recipeID, photoID)
	}
	return fmt.Sprintf("recipes/%s/%s", recipeID, photoID)
}

// forget deletes a recipe photo and its thumbnail from storage.
func (rc *Recipes) forget(ctx context.Context, recipeID, photoID string) {
	_ = rc.Photos.Delete(ctx, recipePhotoKey(recipeID, photoID, false))
	_ = rc.Photos.Delete(ctx, recipePhotoKey(recipeID, photoID, true))
}

// Generate asks the AI for a recipe with what the house has (the expiring items first). It is
// the person's, made by AI, waiting for approval.
func (rc *Recipes) Generate(ctx context.Context, u domain.User, houseID, hint string, english bool) (domain.Recipe, error) {
	stock, expiring, err := rc.stockNames(ctx, u.ID, houseID)
	if err != nil {
		return domain.Recipe{}, err
	}
	if rc.AI == nil {
		return domain.Recipe{}, domain.ErrRecipeAI
	}
	if len(stock) == 0 {
		return domain.Recipe{}, domain.ErrEmptyStock
	}
	hint = strings.TrimSpace(hint)
	if utf8.RuneCountInString(hint) > HintMax {
		hint = string([]rune(hint)[:HintMax])
	}
	f, err := rc.AI.GenerateRecipe(ctx, RecipeIdea{Stock: stock, Expiring: expiring, Hint: hint, English: english})
	if err != nil {
		return domain.Recipe{}, fmt.Errorf("%w: %v", domain.ErrRecipeAI, err)
	}
	if err := f.Clean(); err != nil {
		return domain.Recipe{}, fmt.Errorf("%w: the AI's recipe: %v", domain.ErrRecipeAI, err)
	}
	id, err := rc.Repo.CreateRecipe(ctx, u.ID, f, true)
	if err != nil {
		return domain.Recipe{}, err
	}
	return rc.Repo.Recipe(ctx, id)
}

// Pending is the admins' queue, oldest first.
func (rc *Recipes) Pending(ctx context.Context, u domain.User) ([]domain.Recipe, error) {
	if err := rc.admin(ctx, u); err != nil {
		return nil, err
	}
	return rc.Repo.Pending(ctx)
}

// Review approves a recipe (public) or declines it, with a note for the author. Admins only.
func (rc *Recipes) Review(ctx context.Context, u domain.User, id string, approve bool, note string) (domain.Recipe, error) {
	if err := rc.admin(ctx, u); err != nil {
		return domain.Recipe{}, err
	}
	status, note := domain.RecipeApproved, strings.TrimSpace(note)
	if !approve {
		status = domain.RecipeDeclined
	} else {
		note = ""
	}
	if utf8.RuneCountInString(note) > domain.DeclineNoteMax {
		return domain.Recipe{}, domain.ErrBadRecipe
	}
	if err := rc.Repo.SetStatus(ctx, id, status, u.ID, note); err != nil {
		return domain.Recipe{}, err
	}
	r, err := rc.Repo.Recipe(ctx, id)
	if err == nil && r.Author.ID != u.ID {
		kind := domain.NoticeRecipeApproved
		if !approve {
			kind = domain.NoticeRecipeDeclined
		}
		notify(rc.Notify, []string{r.Author.ID}, domain.Notice{Kind: kind, RecipeID: r.ID, Recipe: r.Title, Text: note})
	}
	return r, err
}

// Admins lists the recipe admins: the configured ones (who signed in at least once) and the
// ones named in the app. Admins only.
func (rc *Recipes) Admins(ctx context.Context, u domain.User) ([]Admin, error) {
	if err := rc.admin(ctx, u); err != nil {
		return nil, err
	}
	var out []Admin
	seen := map[string]bool{}
	for _, h := range rc.ConfigAdmins {
		user, err := rc.Repo.UserByHandle(ctx, h)
		if err == domain.ErrNotFound {
			continue
		} else if err != nil {
			return nil, err
		}
		seen[user.ID] = true
		out = append(out, Admin{user, true})
	}
	named, err := rc.Repo.Admins(ctx)
	if err != nil {
		return nil, err
	}
	for _, user := range named {
		if !seen[user.ID] {
			out = append(out, Admin{user, false})
		}
	}
	return out, nil
}

// AddAdmin makes someone (by @handle, who signed in at least once) a recipe admin. Admins only.
func (rc *Recipes) AddAdmin(ctx context.Context, u domain.User, handle string) (domain.User, error) {
	if err := rc.admin(ctx, u); err != nil {
		return domain.User{}, err
	}
	who, err := rc.Repo.UserByHandle(ctx, strings.TrimPrefix(strings.TrimSpace(handle), "@"))
	if err != nil {
		return who, err
	}
	return who, rc.Repo.AddAdmin(ctx, who.ID, u.ID)
}

// RemoveAdmin takes the role away; the configured admins keep it. Admins only.
func (rc *Recipes) RemoveAdmin(ctx context.Context, u domain.User, userID string) error {
	if err := rc.admin(ctx, u); err != nil {
		return err
	}
	return rc.Repo.RemoveAdmin(ctx, userID)
}
