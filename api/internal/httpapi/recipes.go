package httpapi

import (
	"io"
	"net/http"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/nelsul/easylife/api/internal/domain"
)

type ingredientJSON struct {
	Name     string `json:"name"`
	Amount   string `json:"amount"`
	Optional bool   `json:"optional"`
}

type recipeInput struct {
	Title       string           `json:"title"`
	Summary     string           `json:"summary"`
	Servings    *int             `json:"servings"`
	Minutes     *int             `json:"minutes"`
	Ingredients []ingredientJSON `json:"ingredients"`
	Steps       []string         `json:"steps"`
}

func (in recipeInput) fields() domain.RecipeFields {
	f := domain.RecipeFields{Title: in.Title, Summary: in.Summary, Steps: in.Steps}
	if in.Servings != nil {
		f.Servings = *in.Servings
	}
	if in.Minutes != nil {
		f.Minutes = *in.Minutes
	}
	for _, i := range in.Ingredients {
		f.Ingredients = append(f.Ingredients, domain.Ingredient(i))
	}
	return f
}

type recipeJSON struct {
	ID          string           `json:"id"`
	Title       string           `json:"title"`
	Summary     string           `json:"summary"`
	Servings    *int             `json:"servings"`
	Minutes     *int             `json:"minutes"`
	Ingredients []ingredientJSON `json:"ingredients"`
	Steps       []string         `json:"steps"`
	Photos      []string         `json:"photos"`
	Author      personJSON       `json:"author"`
	Status      string           `json:"status"`
	ByAI        bool             `json:"by_ai"`
	DeclineNote string           `json:"decline_note"`
	Mine        bool             `json:"mine"`
	CreatedAt   time.Time        `json:"created_at"`
	UpdatedAt   time.Time        `json:"updated_at"`
}

func recipe(r domain.Recipe, me domain.User) recipeJSON {
	out := recipeJSON{ID: r.ID, Title: r.Title, Summary: r.Summary, Steps: r.Steps, Photos: r.Photos, Author: person(r.Author),
		Status: string(r.Status), ByAI: r.ByAI, DeclineNote: r.DeclineNote, Mine: r.Author.ID == me.ID,
		CreatedAt: r.CreatedAt, UpdatedAt: r.UpdatedAt, Ingredients: []ingredientJSON{}}
	if r.Servings > 0 {
		out.Servings = &r.Servings
	}
	if r.Minutes > 0 {
		out.Minutes = &r.Minutes
	}
	if out.Photos == nil {
		out.Photos = []string{}
	}
	if out.Steps == nil {
		out.Steps = []string{}
	}
	for _, i := range r.Ingredients {
		out.Ingredients = append(out.Ingredients, ingredientJSON(i))
	}
	return out
}

func recipes(list []domain.Recipe, me domain.User) []recipeJSON {
	out := make([]recipeJSON, 0, len(list))
	for _, r := range list {
		out = append(out, recipe(r, me))
	}
	return out
}

// answer writes one recipe, or the error.
func (s *Server) answerRecipe(w http.ResponseWriter, r *http.Request, status int, rec domain.Recipe, err error) {
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, status, recipe(rec, currentUser(r)))
}

func (s *Server) handleListRecipes(w http.ResponseWriter, r *http.Request) {
	list, err := s.Recipes.List(r.Context(), currentUser(r), r.URL.Query().Get("q"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]any{"recipes": recipes(list, currentUser(r))})
}

func (s *Server) handleCreateRecipe(w http.ResponseWriter, r *http.Request) {
	var in recipeInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	rec, err := s.Recipes.Create(r.Context(), currentUser(r), in.fields())
	s.answerRecipe(w, r, 201, rec, err)
}

func (s *Server) handleGetRecipe(w http.ResponseWriter, r *http.Request) {
	rec, err := s.Recipes.Get(r.Context(), currentUser(r), chi.URLParam(r, "id"))
	s.answerRecipe(w, r, 200, rec, err)
}

func (s *Server) handleUpdateRecipe(w http.ResponseWriter, r *http.Request) {
	var in recipeInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	rec, err := s.Recipes.Update(r.Context(), currentUser(r), chi.URLParam(r, "id"), in.fields())
	s.answerRecipe(w, r, 200, rec, err)
}

func (s *Server) handleDeleteRecipe(w http.ResponseWriter, r *http.Request) {
	if err := s.Recipes.Delete(r.Context(), currentUser(r), chi.URLParam(r, "id")); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}

func (s *Server) handleAddRecipePhoto(w http.ResponseWriter, r *http.Request) {
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, domain.RecipePhotoMax+1))
	if err != nil {
		s.writeError(w, r, domain.ErrBadReceiptPhoto)
		return
	}
	rec, err := s.Recipes.AddPhoto(r.Context(), currentUser(r), chi.URLParam(r, "id"), data)
	s.answerRecipe(w, r, 201, rec, err)
}

func (s *Server) handleDeleteRecipePhoto(w http.ResponseWriter, r *http.Request) {
	if err := s.Recipes.DeletePhoto(r.Context(), currentUser(r), chi.URLParam(r, "id"), chi.URLParam(r, "photoId")); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}

func (s *Server) handleRecipePhoto(w http.ResponseWriter, r *http.Request) {
	u, err := s.Recipes.PhotoURL(r.Context(), currentUser(r), chi.URLParam(r, "id"), chi.URLParam(r, "photoId"), r.URL.Query().Get("size") == "thumb")
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	w.Header().Set("Cache-Control", "private, max-age=600")
	http.Redirect(w, r, u, http.StatusFound)
}

func (s *Server) handleRecipeSuggestions(w http.ResponseWriter, r *http.Request) {
	list, err := s.Recipes.Suggest(r.Context(), currentUser(r), chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type suggestionJSON struct {
		Recipe  recipeJSON `json:"recipe"`
		Have    []string   `json:"have"`
		Missing []string   `json:"missing"`
	}
	out := make([]suggestionJSON, 0, len(list))
	for _, sg := range list {
		sj := suggestionJSON{Recipe: recipe(sg.Recipe, currentUser(r)), Have: sg.Match.Have, Missing: sg.Match.Missing}
		if sj.Missing == nil {
			sj.Missing = []string{}
		}
		out = append(out, sj)
	}
	writeJSON(w, 200, map[string]any{"suggestions": out})
}

func (s *Server) handleGenerateRecipe(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Hint string `json:"hint"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	rec, err := s.Recipes.Generate(r.Context(), currentUser(r), chi.URLParam(r, "id"), in.Hint, english(r))
	s.answerRecipe(w, r, 201, rec, err)
}

func (s *Server) handleRecipeQueue(w http.ResponseWriter, r *http.Request) {
	list, err := s.Recipes.Pending(r.Context(), currentUser(r))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]any{"recipes": recipes(list, currentUser(r))})
}

func (s *Server) handleApproveRecipe(w http.ResponseWriter, r *http.Request) {
	rec, err := s.Recipes.Review(r.Context(), currentUser(r), chi.URLParam(r, "id"), true, "")
	s.answerRecipe(w, r, 200, rec, err)
}

func (s *Server) handleDeclineRecipe(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Note string `json:"note"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	rec, err := s.Recipes.Review(r.Context(), currentUser(r), chi.URLParam(r, "id"), false, in.Note)
	s.answerRecipe(w, r, 200, rec, err)
}

func (s *Server) handleRecipeAdmins(w http.ResponseWriter, r *http.Request) {
	list, err := s.Recipes.Admins(r.Context(), currentUser(r))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type adminJSON struct {
		Person     personJSON `json:"person"`
		Configured bool       `json:"configured"`
	}
	out := make([]adminJSON, 0, len(list))
	for _, a := range list {
		out = append(out, adminJSON{person(a.User), a.Configured})
	}
	writeJSON(w, 200, map[string]any{"admins": out})
}

func (s *Server) handleAddRecipeAdmin(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Handle string `json:"handle"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	who, err := s.Recipes.AddAdmin(r.Context(), currentUser(r), in.Handle)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, person(who))
}

func (s *Server) handleRemoveRecipeAdmin(w http.ResponseWriter, r *http.Request) {
	if err := s.Recipes.RemoveAdmin(r.Context(), currentUser(r), chi.URLParam(r, "userId")); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}
