package httpapi

import (
	"bytes"
	"encoding/json"
	"mime/multipart"
	"net/http"
	"strings"
	"testing"
	"time"
)

// postStatus sends a status as the app does: multipart, with the photo and the optional fields.
func postStatus(t *testing.T, c client, fields map[string]string, out any) int {
	t.Helper()
	var body bytes.Buffer
	mw := multipart.NewWriter(&body)
	fw, _ := mw.CreateFormFile("photo", "photo.jpg")
	_, _ = fw.Write([]byte{0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3})
	for k, v := range fields {
		_ = mw.WriteField(k, v)
	}
	_ = mw.Close()
	req, _ := http.NewRequest("POST", c.url+"/api/status", &body)
	req.Header.Set("Authorization", "Bearer "+c.token)
	req.Header.Set("Content-Type", mw.FormDataContentType())
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	if out != nil {
		_ = json.NewDecoder(res.Body).Decode(out)
	}
	return res.StatusCode
}

type feedOut struct {
	Mine    []statusPostJSON
	Friends []struct {
		Person personJSON
		Posts  []statusPostJSON
		Unseen int
	}
}

func (f feedOut) captions() []string {
	out := []string{}
	for _, fr := range f.Friends {
		for _, p := range fr.Posts {
			out = append(out, fr.Person.Handle+":"+p.Caption)
		}
	}
	return out
}

func TestStatus(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla", "davi", "zoe")
	ana, bruno, carla, davi, zoe := ts.as("ana"), ts.as("bruno"), ts.as("carla"), ts.as("davi"), ts.as("zoe")
	now := time.Now()
	ts.status.Now = func() time.Time { return now }

	// Until she chooses, all of Ana's friends see her posts.
	var aud struct {
		Mode    string
		People  []string
		Friends []struct {
			AccountID string `json:"account_id"`
			Handle    string
		}
	}
	if code := ana.do("GET", "/api/status/audience", nil, &aud); code != 200 || aud.Mode != "all" || len(aud.Friends) != 3 {
		t.Fatalf("audience: %d %+v", code, aud)
	}
	var e errOut
	if code := postStatus(t, zoe, nil, &e); code != 422 || e.Code != "no_audience" {
		t.Fatalf("nobody to see it: %d %+v", code, e)
	}
	if code := postStatus(t, ana, map[string]string{"caption": strings.Repeat("a", 151)}, &e); code != 400 || e.Code != "caption" {
		t.Fatalf("long caption: %d %+v", code, e)
	}

	var cake recipeJSON
	ana.do("POST", "/api/recipes", newRecipe("Bolo", "Ovos"), &cake)
	var first statusPostJSON
	if code := postStatus(t, ana, map[string]string{"caption": "Bolo de domingo", "recipe_id": cake.ID}, &first); code != 201 || first.Recipe == nil || first.Recipe.Title != "Bolo" {
		t.Fatalf("post: %d %+v", code, first)
	}
	if first.ExpiresAt.Sub(first.CreatedAt).Round(time.Hour) != 24*time.Hour {
		t.Fatalf("lives 24 hours: %+v", first)
	}
	// From now on, everyone but Carla; and one post for Davi only.
	if code := ana.do("PUT", "/api/status/audience", audienceJSON{Mode: "except", People: []string{ts.accounts.account("carla")}}, nil); code != 204 {
		t.Fatalf("set audience: %d", code)
	}
	if code := ana.do("PUT", "/api/status/audience", audienceJSON{Mode: "some"}, &e); code != 400 || e.Code != "bad_audience" {
		t.Fatalf("bad mode: %d %+v", code, e)
	}
	var second, third statusPostJSON
	now = now.Add(time.Minute)
	postStatus(t, ana, map[string]string{"caption": "Almoço"}, &second)
	now = now.Add(time.Minute)
	only, _ := json.Marshal(audienceJSON{Mode: "only", People: []string{ts.accounts.account("davi")}})
	postStatus(t, ana, map[string]string{"caption": "Só pro Davi", "audience": string(only)}, &third)

	var feed feedOut
	check := func(c client, want string) {
		t.Helper()
		feed = feedOut{}
		c.do("GET", "/api/status", nil, &feed)
		if got := strings.Join(feed.captions(), ", "); got != want {
			t.Fatalf("%s sees %q, want %q", c.token, got, want)
		}
	}
	check(bruno, "ana:Bolo de domingo, ana:Almoço")
	if feed.Friends[0].Unseen != 2 || feed.Friends[0].Posts[0].Recipe != nil {
		t.Fatalf("bruno's feed (the recipe is still pending, so no link): %+v", feed)
	}
	ana.do("POST", "/api/recipes/"+cake.ID+"/approve", nil, nil)
	check(carla, "ana:Bolo de domingo")
	if r := feed.Friends[0].Posts[0].Recipe; r == nil || r.Title != "Bolo" {
		t.Fatalf("an approved recipe's link: %+v", feed)
	}
	check(davi, "ana:Bolo de domingo, ana:Almoço, ana:Só pro Davi")
	check(zoe, "")

	// The photo: viewers and the author only.
	noRedirect := &http.Client{CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	photo := func(c client, id string) int {
		req, _ := http.NewRequest("GET", c.url+"/api/status/"+id+"/photo", nil)
		req.Header.Set("Authorization", "Bearer "+c.token)
		res, err := noRedirect.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		res.Body.Close()
		return res.StatusCode
	}
	if photo(bruno, first.ID) != 302 || photo(ana, third.ID) != 302 || photo(bruno, third.ID) != 404 || photo(zoe, first.ID) != 404 {
		t.Fatal("photo access")
	}
	// Stored as the full picture and a thumbnail, each fitted by the image processor.
	if full, thumb := ts.photos.data["status/"+first.ID], ts.photos.data["status/"+first.ID+"/thumb"]; !strings.HasSuffix(string(full), "1600") || !strings.HasSuffix(string(thumb), "400") {
		t.Fatalf("stored: %q %q", full, thumb)
	}
	req, _ := http.NewRequest("GET", bruno.url+"/api/status/"+first.ID+"/photo?size=thumb", nil)
	req.Header.Set("Authorization", "Bearer "+bruno.token)
	if res, err := noRedirect.Do(req); err != nil || res.StatusCode != 302 || !strings.HasSuffix(res.Header.Get("Location"), "/status/"+first.ID+"/thumb") {
		t.Fatalf("thumbnail link: %v %v", err, res.Header.Get("Location"))
	}

	// Views, reactions and replies; only the author sees them.
	if code := bruno.do("POST", "/api/status/"+first.ID+"/seen", nil, nil); code != 204 {
		t.Fatalf("seen: %d", code)
	}
	if code := bruno.do("PUT", "/api/status/"+first.ID+"/reaction", map[string]string{"emoji": "🍕"}, &e); code != 400 || e.Code != "bad_reaction" {
		t.Fatalf("bad reaction: %d %+v", code, e)
	}
	bruno.do("PUT", "/api/status/"+first.ID+"/reaction", map[string]string{"emoji": "🔥"}, nil)
	var reply replyJSON
	if code := davi.do("POST", "/api/status/"+first.ID+"/replies", map[string]string{"text": "Que delícia!"}, &reply); code != 201 || reply.Person.Handle != "davi" {
		t.Fatalf("reply: %d %+v", code, reply)
	}
	if code := ana.do("PUT", "/api/status/"+first.ID+"/reaction", map[string]string{"emoji": "🔥"}, &e); code != 409 || e.Code != "own_status" {
		t.Fatalf("own reaction: %d %+v", code, e)
	}
	if code := zoe.do("POST", "/api/status/"+first.ID+"/replies", map[string]string{"text": "oi"}, nil); code != 404 {
		t.Fatalf("stranger replies: %d", code)
	}
	check(bruno, "ana:Bolo de domingo, ana:Almoço")
	if p := feed.Friends[0].Posts[0]; !p.Seen || p.Reaction != "🔥" || feed.Friends[0].Unseen != 1 || p.ViewCount != nil {
		t.Fatalf("bruno's view: %+v", feed.Friends[0])
	}
	ana.do("GET", "/api/status", nil, &feed)
	if len(feed.Mine) != 3 || *feed.Mine[0].ViewCount != 2 || *feed.Mine[1].ViewCount != 0 {
		t.Fatalf("ana's own: %+v", feed.Mine)
	}
	var act struct {
		Views []struct {
			Person   personJSON
			Reaction string
		}
		Replies []replyJSON
	}
	if code := ana.do("GET", "/api/status/"+first.ID+"/activity", nil, &act); code != 200 || len(act.Views) != 2 || len(act.Replies) != 1 || act.Replies[0].Text != "Que delícia!" {
		t.Fatalf("activity: %d %+v", code, act)
	}
	reactions := map[string]string{}
	for _, v := range act.Views {
		reactions[v.Person.Handle] = v.Reaction
	}
	if reactions["bruno"] != "🔥" || reactions["davi"] != "" {
		t.Fatalf("reactions: %+v", reactions)
	}
	if code := bruno.do("GET", "/api/status/"+first.ID+"/activity", nil, &e); code != 403 || e.Code != "author_only" {
		t.Fatalf("someone else's activity: %d %+v", code, e)
	}

	// Taking one down; and after 24 hours, all gone for good.
	if code := bruno.do("DELETE", "/api/status/"+second.ID, nil, nil); code != 403 {
		t.Fatalf("someone else deletes: %d", code)
	}
	if code := ana.do("DELETE", "/api/status/"+second.ID, nil, nil); code != 204 {
		t.Fatalf("delete: %d", code)
	}
	check(bruno, "ana:Bolo de domingo")
	now = now.Add(24 * time.Hour)
	check(bruno, "")
	if photo(ana, third.ID) != 404 {
		t.Fatal("an expired post's photo")
	}
	if err := ts.status.CleanExpired(t.Context()); err != nil {
		t.Fatal(err)
	}
	for key := range ts.photos.data {
		if strings.HasPrefix(key, "status/") {
			t.Fatalf("photo left behind: %s", key)
		}
	}
}
