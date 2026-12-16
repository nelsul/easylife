package httpapi

import (
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/nelsul/easylife/api/internal/domain"
)

func newRecipe(title string, ingredients ...string) recipeInput {
	in := recipeInput{Title: title, Steps: []string{"Prepare.", "Serve."}}
	for _, i := range ingredients {
		in.Ingredients = append(in.Ingredients, ingredientJSON{Name: i, Amount: "1"})
	}
	return in
}

type recipesOut struct{ Recipes []recipeJSON }

func (o recipesOut) titles() []string {
	out := []string{}
	for _, r := range o.Recipes {
		out = append(out, r.Title)
	}
	return out
}

func TestRecipes(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla", "davi")
	base := newHouse(t, ts) // Ana (an admin, by configuration) and Bruno
	ana, bruno, carla, davi := ts.as("ana"), ts.as("bruno"), ts.as("carla"), ts.as("davi")

	var me struct {
		RecipeAdmin bool `json:"recipe_admin"`
	}
	if ana.do("GET", "/api/me", nil, &me); !me.RecipeAdmin {
		t.Fatal("ana is an admin")
	}
	if bruno.do("GET", "/api/me", nil, &me); me.RecipeAdmin {
		t.Fatal("bruno isn't")
	}

	var e errOut
	if code := bruno.do("POST", "/api/recipes", newRecipe("Omelete"), &e); code != 400 || e.Code != "bad_recipe" {
		t.Fatalf("no ingredients: %d %+v", code, e)
	}
	var omelete recipeJSON
	if code := bruno.do("POST", "/api/recipes", newRecipe("Omelete", "Ovos", "Sal"), &omelete); code != 201 || omelete.Status != "pending" || !omelete.Mine || omelete.Author.Handle != "bruno" {
		t.Fatalf("create: %d %+v", code, omelete)
	}
	// Pending: the author's house (and the admins) see it; others don't.
	if code := carla.do("GET", "/api/recipes/"+omelete.ID, nil, nil); code != 404 {
		t.Fatalf("outsider sees a pending recipe: %d", code)
	}
	var list recipesOut
	if ana.do("GET", "/api/recipes", nil, &list); !reflect.DeepEqual(list.titles(), []string{"Omelete"}) {
		t.Fatalf("house sees it: %v", list.titles())
	}
	if carla.do("GET", "/api/recipes", nil, &list); len(list.Recipes) != 0 {
		t.Fatalf("outsider list: %v", list.titles())
	}
	if code := carla.do("PUT", "/api/recipes/"+omelete.ID, newRecipe("Mine now", "x"), &e); code != 404 {
		t.Fatalf("outsider edits: %d", code)
	}
	if code := ana.do("PUT", "/api/recipes/"+omelete.ID, newRecipe("Ana's", "x"), &e); code != 403 || e.Code != "author_only" {
		t.Fatalf("housemate edits: %d %+v", code, e)
	}

	// The queue, approval, and back to the queue on an edit or a new photo.
	var cake recipeJSON
	carla.do("POST", "/api/recipes", newRecipe("Bolo", "Ovos", "Leite", "Farinha de trigo"), &cake)
	if code := bruno.do("GET", "/api/recipes/review", nil, &e); code != 403 || e.Code != "admin_only" {
		t.Fatalf("non-admin queue: %d %+v", code, e)
	}
	if code := bruno.do("POST", "/api/recipes/"+cake.ID+"/approve", nil, &e); code != 403 {
		t.Fatalf("non-admin approves: %d", code)
	}
	if ana.do("GET", "/api/recipes/review", nil, &list); !reflect.DeepEqual(list.titles(), []string{"Omelete", "Bolo"}) {
		t.Fatalf("queue: %v", list.titles())
	}
	var got recipeJSON
	if code := ana.do("POST", "/api/recipes/"+omelete.ID+"/approve", nil, &got); code != 200 || got.Status != "approved" {
		t.Fatalf("approve: %d %+v", code, got)
	}
	if code := carla.do("GET", "/api/recipes/"+omelete.ID, nil, &got); code != 200 || got.Mine {
		t.Fatalf("public: %d %+v", code, got)
	}
	ana.do("POST", "/api/recipes/"+cake.ID+"/decline", map[string]string{"note": "Faltam as quantidades."}, &got)
	if carla.do("GET", "/api/recipes/"+cake.ID, nil, &got); got.Status != "declined" || got.DeclineNote != "Faltam as quantidades." {
		t.Fatalf("declined: %+v", got)
	}
	if code := bruno.do("GET", "/api/recipes/"+cake.ID, nil, nil); code != 404 {
		t.Fatalf("declined is private: %d", code)
	}
	edit := newRecipe("Omelete de queijo", "Ovos", "Queijo")
	edit.Minutes = new(int)
	*edit.Minutes = 10
	if code := bruno.do("PUT", "/api/recipes/"+omelete.ID, edit, &got); code != 200 || got.Status != "pending" || *got.Minutes != 10 {
		t.Fatalf("edit: %d %+v", code, got)
	}
	if code := carla.do("GET", "/api/recipes/"+omelete.ID, nil, nil); code != 404 {
		t.Fatalf("an edited recipe waits for approval again: %d", code)
	}
	ana.do("POST", "/api/recipes/"+omelete.ID+"/approve", nil, nil)
	if code := postJPEG(t, carla, "/api/recipes/"+omelete.ID+"/photos", &e); code != 403 || e.Code != "author_only" {
		t.Fatalf("someone else's photo: %d %+v", code, e)
	}
	if code := postJPEG(t, bruno, "/api/recipes/"+omelete.ID+"/photos", &got); code != 201 || got.Status != "pending" || len(got.Photos) != 1 {
		t.Fatalf("photo: %d %+v", code, got)
	}
	noRedirect := &http.Client{CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	photo := func(c client, id, photoID string) int {
		req, _ := http.NewRequest("GET", c.url+"/api/recipes/"+id+"/photos/"+photoID, nil)
		req.Header.Set("Authorization", "Bearer "+c.token)
		res, err := noRedirect.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		res.Body.Close()
		if res.StatusCode == 302 && !strings.HasPrefix(res.Header.Get("Location"), "https://photos.example.test/recipes/"+id+"/") {
			t.Fatalf("photo link: %s", res.Header.Get("Location"))
		}
		return res.StatusCode
	}
	if photo(ana, omelete.ID, got.Photos[0]) != 302 || photo(carla, omelete.ID, got.Photos[0]) != 404 {
		t.Fatal("photo reads")
	}
	if _, ok := ts.photos.data["recipes/"+omelete.ID+"/"+got.Photos[0]+"/thumb"]; !ok {
		t.Fatal("recipe thumbnail stored")
	}
	for range domain.RecipePhotosMax - 1 {
		postJPEG(t, bruno, "/api/recipes/"+omelete.ID+"/photos", nil)
	}
	if code := postJPEG(t, bruno, "/api/recipes/"+omelete.ID+"/photos", &e); code != 409 || e.Code != "recipe_photos" {
		t.Fatalf("eleventh photo: %d %+v", code, e)
	}
	if code := bruno.do("DELETE", "/api/recipes/"+omelete.ID+"/photos/"+got.Photos[0], nil, nil); code != 204 {
		t.Fatalf("delete photo: %d", code)
	}
	ana.do("POST", "/api/recipes/"+omelete.ID+"/approve", nil, nil)
	ana.do("POST", "/api/recipes/"+cake.ID+"/approve", nil, nil)
	var sushi recipeJSON
	carla.do("POST", "/api/recipes", newRecipe("Sushi", "Arroz", "Peixe"), &sushi)
	ana.do("POST", "/api/recipes/"+sushi.ID+"/approve", nil, nil)

	// Suggestions: by what the house has; staples never missing; nothing in hand, left out.
	for _, name := range []string{"Ovos caipiras", "Leite integral", "Queijo"} {
		ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: name, Category: "dairy_eggs"}}, nil)
	}
	var sugg struct {
		Suggestions []struct {
			Recipe        recipeJSON
			Have, Missing []string
		}
	}
	if code := bruno.do("GET", base+"/recipes/suggestions", nil, &sugg); code != 200 || len(sugg.Suggestions) != 2 {
		t.Fatalf("suggestions: %d %+v", code, sugg)
	}
	first, second := sugg.Suggestions[0], sugg.Suggestions[1]
	if first.Recipe.Title != "Omelete de queijo" || len(first.Missing) != 0 || second.Recipe.Title != "Bolo" ||
		!reflect.DeepEqual(second.Missing, []string{"Farinha de trigo"}) || !reflect.DeepEqual(second.Have, []string{"Ovos", "Leite"}) {
		t.Fatalf("ranking: %+v", sugg.Suggestions)
	}
	if code := carla.do("GET", base+"/recipes/suggestions", nil, nil); code != 404 {
		t.Fatalf("outsider's suggestions: %d", code)
	}

	// The AI's recipe: the asker's, by AI, waiting for approval.
	ts.cook.recipe = domain.RecipeFields{Title: "Fritada", Ingredients: []domain.Ingredient{{Name: "Ovos caipiras", Amount: "4"}}, Steps: []string{"Frite."}}
	if code := bruno.do("POST", base+"/recipes/generate", map[string]string{"hint": "jantar"}, &got); code != 201 || !got.ByAI || !got.Mine || got.Status != "pending" {
		t.Fatalf("generate: %d %+v", code, got)
	}
	if ts.cook.idea.Hint != "jantar" || len(ts.cook.idea.Stock) != 3 || ts.cook.idea.English {
		t.Fatalf("idea: %+v", ts.cook.idea)
	}
	var h houseJSON
	davi.do("POST", "/api/houses", houseInput{Name: "Empty"}, &h)
	if code := davi.do("POST", "/api/houses/"+h.ID+"/recipes/generate", map[string]string{}, &e); code != 422 || e.Code != "empty_stock" {
		t.Fatalf("empty stock: %d %+v", code, e)
	}

	// Admins: the configured one stays; others are named and removed in the app.
	var admins struct {
		Admins []struct {
			Person     personJSON
			Configured bool
		}
	}
	if ana.do("GET", "/api/recipes/admins", nil, &admins); len(admins.Admins) != 1 || !admins.Admins[0].Configured {
		t.Fatalf("admins: %+v", admins)
	}
	if code := bruno.do("POST", "/api/recipes/admins", map[string]string{"handle": "carla"}, nil); code != 403 {
		t.Fatalf("non-admin names: %d", code)
	}
	if code := ana.do("POST", "/api/recipes/admins", map[string]string{"handle": "@nobody"}, nil); code != 404 {
		t.Fatalf("unknown handle: %d", code)
	}
	var carlaP personJSON
	if code := ana.do("POST", "/api/recipes/admins", map[string]string{"handle": "@Carla"}, &carlaP); code != 201 {
		t.Fatalf("name admin: %d", code)
	}
	if code := carla.do("GET", "/api/recipes/review", nil, &list); code != 200 || !reflect.DeepEqual(list.titles(), []string{"Fritada"}) {
		t.Fatalf("new admin's queue: %d %v", code, list.titles())
	}
	if code := carla.do("DELETE", "/api/recipes/"+got.ID, nil, nil); code != 204 {
		t.Fatalf("admin deletes: %d", code)
	}
	var anaP personJSON
	ana.do("GET", "/api/me", nil, &anaP)
	if code := carla.do("DELETE", "/api/recipes/admins/"+anaP.ID, nil, nil); code != 404 {
		t.Fatalf("the configured admin stays: %d", code)
	}
	if code := ana.do("DELETE", "/api/recipes/admins/"+carlaP.ID, nil, nil); code != 204 {
		t.Fatalf("remove admin: %d", code)
	}
	if code := carla.do("GET", "/api/recipes/review", nil, nil); code != 403 {
		t.Fatalf("removed admin: %d", code)
	}
}
