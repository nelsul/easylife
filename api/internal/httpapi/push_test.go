package httpapi

import (
	"context"
	"reflect"
	"strings"
	"testing"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

func TestPush(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	ana, bruno, carla := ts.as("ana"), ts.as("bruno"), ts.as("carla")
	anaPhone, brunoPhone, carlaPhone := strings.Repeat("a1", 32), strings.Repeat("b2", 32), strings.Repeat("c3", 32)

	var e errOut
	for _, bad := range []string{"", "short", strings.Repeat("zz", 32), strings.Repeat("a", 201)} {
		if code := ana.do("POST", "/api/me/devices", map[string]any{"token": bad}, &e); code != 400 || e.Code != "bad_device" {
			t.Fatalf("bad token %q: %d %+v", bad, code, e)
		}
	}
	for c, tok := range map[*client]string{&ana: anaPhone, &bruno: brunoPhone, &carla: carlaPhone} {
		if code := c.do("POST", "/api/me/devices", map[string]any{"token": strings.ToUpper(tok), "sandbox": true}, nil); code != 204 {
			t.Fatalf("register: %d", code)
		}
	}
	// A phone that changed hands moves to its new person; a gone one is forgotten.
	gone := strings.Repeat("00", 32)
	ana.do("POST", "/api/me/devices", map[string]any{"token": gone}, nil)

	// An invite: Bruno's phone hears it.
	var h houseJSON
	ana.do("POST", "/api/houses", houseInput{Name: "Apartment"}, &h)
	base := "/api/houses/" + h.ID
	ana.do("POST", base+"/invites", map[string]string{"account_id": ts.accounts.account("bruno")}, nil)
	want := []sentPush{{brunoPhone, domain.Notice{Kind: domain.NoticeInvited, HouseID: h.ID, House: "Apartment", Actor: "Ana"}}}
	if got := ts.sender.take(); !reflect.DeepEqual(got, want) {
		t.Fatalf("invite pushes: %+v", got)
	}
	bruno.do("POST", "/api/invites/"+h.ID+"/accept", nil, nil)
	if got := ts.sender.take(); len(got) != 0 {
		t.Fatalf("accepting pushes nothing: %+v", got)
	}

	// A request through the link: the owner hears it (and her gone phone is forgotten); then
	// Carla hears she's in.
	var link linkJSON
	ana.do("POST", base+"/link", nil, &link)
	carla.do("POST", "/api/join/"+link.Code, nil, nil)
	want = []sentPush{{anaPhone, domain.Notice{Kind: domain.NoticeJoinRequest, HouseID: h.ID, House: "Apartment", Actor: "Carla"}}}
	if got := ts.sender.take(); !reflect.DeepEqual(got, want) {
		t.Fatalf("request pushes: %+v", got)
	}
	ana.do("POST", base+"/link", nil, &link)
	var me personJSON
	carla.do("GET", "/api/me", nil, &me)
	ana.do("POST", base+"/requests/"+me.ID+"/approve", nil, nil)
	want = []sentPush{{carlaPhone, domain.Notice{Kind: domain.NoticeJoinApproved, HouseID: h.ID, House: "Apartment"}}}
	if got := ts.sender.take(); !reflect.DeepEqual(got, want) {
		t.Fatalf("approval pushes: %+v", got)
	}

	// Expiring: with 3 days (the default), what expires from today to 3 days out, soonest first,
	// once per date.
	today := time.Date(2026, 12, 15, 9, 0, 0, 0, time.UTC)
	add := func(name, expires string) string {
		var it stockJSON
		ana.do("POST", base+"/stock", stockInput{itemFieldsJSON: itemFieldsJSON{Name: name, Category: "dairy_eggs"}, ExpiresOn: &expires}, &it)
		return it.ID
	}
	add("Iogurte", "2026-12-17")
	milk := add("Leite", "2026-12-15")
	add("Queijo", "2026-12-25")    // too far
	add("Requeijão", "2026-12-14") // already expired: no news
	if err := ts.stock.NotifyExpiring(context.Background(), today); err != nil {
		t.Fatal(err)
	}
	got := ts.sender.take()
	if len(got) != 3 || !reflect.DeepEqual(got[0].Notice.Items, []string{"Leite", "Iogurte"}) || got[0].Notice.House != "Apartment" {
		t.Fatalf("expiring pushes: %+v", got)
	}
	if ts.stock.NotifyExpiring(context.Background(), today); len(ts.sender.take()) != 0 {
		t.Fatal("told twice")
	}
	day := "2026-12-16"
	if code := ana.do("PUT", base+"/stock/"+milk, stockInput{itemFieldsJSON: itemFieldsJSON{Name: "Leite", Category: "dairy_eggs"}, ExpiresOn: &day}, nil); code != 200 {
		t.Fatalf("new date: %d", code)
	}
	ts.stock.NotifyExpiring(context.Background(), today)
	if got := ts.sender.take(); len(got) != 3 || !reflect.DeepEqual(got[0].Notice.Items, []string{"Leite"}) {
		t.Fatalf("a new date is told again: %+v", got)
	}

	// Signing out: the phone stops getting pushes.
	if code := bruno.do("DELETE", "/api/me/devices/"+brunoPhone, nil, nil); code != 204 {
		t.Fatalf("unregister: %d", code)
	}
	add("Manteiga", "2026-12-15")
	ts.stock.NotifyExpiring(context.Background(), today)
	if got := ts.sender.take(); len(got) != 2 {
		t.Fatalf("after sign-out: %+v", got)
	}
}

func TestAuthorPushes(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla")
	ana, bruno, carla := ts.as("ana"), ts.as("bruno"), ts.as("carla")
	brunoPhone, carlaPhone := strings.Repeat("b2", 32), strings.Repeat("c3", 32)
	bruno.do("POST", "/api/me/devices", map[string]any{"token": brunoPhone}, nil)
	carla.do("POST", "/api/me/devices", map[string]any{"token": carlaPhone}, nil)

	// Reviews reach the author (Ana is an admin); an admin's own recipe tells nobody.
	var r recipeJSON
	bruno.do("POST", "/api/recipes", newRecipe("Bolo", "Ovos"), &r)
	ana.do("POST", "/api/recipes/"+r.ID+"/decline", map[string]string{"note": "Faltam quantidades"}, nil)
	want := []sentPush{{brunoPhone, domain.Notice{Kind: domain.NoticeRecipeDeclined, RecipeID: r.ID, Recipe: "Bolo", Text: "Faltam quantidades"}}}
	if got := ts.sender.take(); !reflect.DeepEqual(got, want) {
		t.Fatalf("declined: %+v", got)
	}
	ana.do("POST", "/api/recipes/"+r.ID+"/approve", nil, nil)
	if got := ts.sender.take(); len(got) != 1 || got[0].Notice.Kind != domain.NoticeRecipeApproved || got[0].Notice.Text != "" {
		t.Fatalf("approved: %+v", got)
	}
	var own recipeJSON
	ana.do("POST", "/api/recipes", newRecipe("Pudim", "Leite"), &own)
	ana.do("POST", "/api/recipes/"+own.ID+"/approve", nil, nil)
	if got := ts.sender.take(); len(got) != 0 {
		t.Fatalf("own review: %+v", got)
	}

	// Reactions and replies reach the status's author; taking a reaction back doesn't.
	var post statusPostJSON
	postStatus(t, carla, map[string]string{"caption": "Almoço"}, &post)
	bruno.do("PUT", "/api/status/"+post.ID+"/reaction", map[string]string{"emoji": "🔥"}, nil)
	bruno.do("PUT", "/api/status/"+post.ID+"/reaction", map[string]string{"emoji": ""}, nil)
	bruno.do("POST", "/api/status/"+post.ID+"/replies", map[string]string{"text": "Que delícia!"}, nil)
	want = []sentPush{
		{carlaPhone, domain.Notice{Kind: domain.NoticeStatusReaction, PostID: post.ID, Actor: "Bruno", Emoji: "🔥"}},
		{carlaPhone, domain.Notice{Kind: domain.NoticeStatusReply, PostID: post.ID, Actor: "Bruno", Text: "Que delícia!"}},
	}
	if got := ts.sender.take(); !reflect.DeepEqual(got, want) {
		t.Fatalf("status: %+v", got)
	}
}
