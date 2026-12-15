package httpapi

import (
	"io"
	"net/http"
	"strings"
	"testing"
	"time"
)

type friendsOut struct {
	Friends []struct {
		AccountID string `json:"account_id"`
		Handle    string
		State     string
	}
}

func (f friendsOut) state(handle string) string {
	for _, x := range f.Friends {
		if x.Handle == handle {
			return x.State
		}
	}
	return "absent"
}

type waitingOut struct {
	Invites  []waitingJSON
	Requests []waitingJSON
}

type joinOut struct {
	House cardJSON
	State string
}

type errOut struct{ Error, Code string }

func TestJoiningByInvite(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla", "zoe")
	ana, bruno, carla := ts.as("ana"), ts.as("bruno"), ts.as("carla")
	var h houseJSON
	ana.do("POST", "/api/houses", houseInput{Name: "Apartment"}, &h)
	base := "/api/houses/" + h.ID

	if code := bruno.do("GET", base+"/friends", nil, nil); code != 404 {
		t.Fatalf("outsider lists friends: %d", code)
	}
	var friends friendsOut
	if code := ana.do("GET", base+"/friends", nil, &friends); code != 200 || friends.state("bruno") != "none" || friends.state("zoe") != "absent" {
		t.Fatalf("friends: %d %+v", code, friends)
	}

	var e errOut
	if code := ana.do("POST", base+"/invites", map[string]string{"account_id": ts.accounts.account("zoe")}, &e); code != 403 || e.Code != "not_friends" {
		t.Fatalf("invite a stranger: %d %+v", code, e)
	}
	var inv struct {
		Person personJSON
		State  string
	}
	if code := ana.do("POST", base+"/invites", map[string]string{"account_id": ts.accounts.account("bruno")}, &inv); code != 200 || inv.State != "invited" || inv.Person.Handle != "bruno" {
		t.Fatalf("invite: %d %+v", code, inv)
	}
	ana.do("GET", base+"/friends", nil, &friends)
	if friends.state("bruno") != "invited" {
		t.Fatalf("bruno after invite: %+v", friends)
	}
	var waiting waitingOut
	if code := ana.do("GET", base+"/waiting", nil, &waiting); code != 200 || len(waiting.Invites) != 1 || len(waiting.Requests) != 0 {
		t.Fatalf("waiting: %d %+v", code, waiting)
	}

	// Bruno sees the invite with the house's card, and accepts.
	var mine struct {
		Invites []struct {
			House     cardJSON
			InvitedBy personJSON `json:"invited_by"`
		}
	}
	if code := bruno.do("GET", "/api/invites", nil, &mine); code != 200 || len(mine.Invites) != 1 || mine.Invites[0].House.Name != "Apartment" ||
		mine.Invites[0].House.Owner.Handle != "ana" || mine.Invites[0].InvitedBy.Handle != "ana" {
		t.Fatalf("my invites: %d %+v", code, mine)
	}
	var joined houseJSON
	if code := bruno.do("POST", "/api/invites/"+h.ID+"/accept", nil, &joined); code != 200 || joined.Role != "member" || joined.MemberCount != 2 {
		t.Fatalf("accept: %d %+v", code, joined)
	}
	if code := ana.do("POST", base+"/invites", map[string]string{"account_id": ts.accounts.account("bruno")}, &e); code != 409 || e.Code != "already_member" {
		t.Fatalf("invite a member: %d %+v", code, e)
	}
	// Members don't invite.
	if code := bruno.do("POST", base+"/invites", map[string]string{"account_id": ts.accounts.account("carla")}, &e); code != 403 || e.Code != "owner_only" {
		t.Fatalf("member invites: %d %+v", code, e)
	}

	// Carla declines; then there is nothing left to decline.
	ana.do("POST", base+"/invites", map[string]string{"account_id": ts.accounts.account("carla")}, nil)
	if code := carla.do("DELETE", "/api/invites/"+h.ID, nil, nil); code != 204 {
		t.Fatalf("decline: %d", code)
	}
	if code := carla.do("DELETE", "/api/invites/"+h.ID, nil, nil); code != 404 {
		t.Fatalf("decline twice: %d", code)
	}
	if code := carla.do("POST", "/api/invites/"+h.ID+"/accept", nil, nil); code != 404 {
		t.Fatalf("accept without invite: %d", code)
	}
}

func TestJoiningByLink(t *testing.T) {
	ts := newTestServerWith(t, "ana", "bruno", "carla", "davi", "zoe")
	ana, carla, davi, zoe := ts.as("ana"), ts.as("carla"), ts.as("davi"), ts.as("zoe")
	var h houseJSON
	ana.do("POST", "/api/houses", houseInput{Name: "Apartment"}, &h)
	base := "/api/houses/" + h.ID

	var current struct{ Link *linkJSON }
	if code := ana.do("GET", base+"/link", nil, &current); code != 200 || current.Link != nil {
		t.Fatalf("no link yet: %d %+v", code, current)
	}
	var link linkJSON
	if code := ana.do("POST", base+"/link", nil, &link); code != 201 || len(link.Code) != 10 ||
		link.URL != "https://easylife.example.test/join/"+link.Code || time.Until(link.ExpiresAt) < 6*24*time.Hour {
		t.Fatalf("new link: %d %+v", code, link)
	}
	if code := davi.do("POST", base+"/link", nil, nil); code != 404 {
		t.Fatalf("outsider makes a link: %d", code)
	}

	// Davi opens the link, asks to join, and the owner approves.
	var j joinOut
	if code := davi.do("GET", "/api/join/"+link.Code, nil, &j); code != 200 || j.State != "none" || j.House.Name != "Apartment" || j.House.Owner.Handle != "ana" {
		t.Fatalf("preview: %d %+v", code, j)
	}
	if code := davi.do("POST", "/api/join/"+link.Code, nil, &j); code != 200 || j.State != "requested" {
		t.Fatalf("request: %d %+v", code, j)
	}
	if code := davi.do("GET", base, nil, nil); code != 404 {
		t.Fatalf("requested but not in yet: %d", code)
	}
	var waiting waitingOut
	ana.do("GET", base+"/waiting", nil, &waiting)
	if len(waiting.Requests) != 1 || waiting.Requests[0].Handle != "davi" {
		t.Fatalf("waiting: %+v", waiting)
	}
	if code := ana.do("POST", base+"/requests/"+waiting.Requests[0].ID+"/approve", nil, nil); code != 204 {
		t.Fatalf("approve: %d", code)
	}
	if code := davi.do("GET", base, nil, nil); code != 200 {
		t.Fatalf("approved: %d", code)
	}

	// Anyone with the link may ask, friends or not; the owner may decline.
	zoe.do("POST", "/api/join/"+link.Code, nil, &j)
	ana.do("GET", base+"/waiting", nil, &waiting)
	if len(waiting.Requests) != 1 || waiting.Requests[0].Handle != "zoe" {
		t.Fatalf("zoe's request: %+v", waiting)
	}
	if code := ana.do("DELETE", base+"/requests/"+waiting.Requests[0].ID, nil, nil); code != 204 {
		t.Fatalf("decline request: %d", code)
	}
	if zoe.do("GET", "/api/join/"+link.Code, nil, &j); j.State != "none" {
		t.Fatalf("after decline: %+v", j)
	}

	// Carla asks and takes it back.
	carla.do("POST", "/api/join/"+link.Code, nil, nil)
	if code := carla.do("DELETE", "/api/requests/"+h.ID, nil, nil); code != 204 {
		t.Fatalf("withdraw: %d", code)
	}

	// Someone the owner invited is let in at once through the link.
	ana.do("POST", base+"/invites", map[string]string{"account_id": ts.accounts.account("carla")}, nil)
	if code := carla.do("POST", "/api/join/"+link.Code, nil, &j); code != 200 || j.State != "member" {
		t.Fatalf("invited joins by link: %d %+v", code, j)
	}

	// A new link replaces the old one.
	var newer linkJSON
	ana.do("POST", base+"/link", nil, &newer)
	var e errOut
	if code := zoe.do("GET", "/api/join/"+link.Code, nil, &e); code != 410 || e.Code != "link_expired" {
		t.Fatalf("replaced link: %d %+v", code, e)
	}
	// Links stop working after 7 days.
	ts.joining.Now = func() time.Time { return time.Now().Add(8 * 24 * time.Hour) }
	if code := zoe.do("POST", "/api/join/"+newer.Code, nil, &e); code != 410 || e.Code != "link_expired" {
		t.Fatalf("expired link: %d %+v", code, e)
	}
	if ana.do("GET", base+"/link", nil, &current); current.Link != nil {
		t.Fatalf("expired link still shown: %+v", current)
	}
	// Members may still open it and see their house.
	if code := davi.do("GET", "/api/join/"+newer.Code, nil, &j); code != 200 || j.State != "member" {
		t.Fatalf("member opens an old link: %d %+v", code, j)
	}
}

func TestJoinPage(t *testing.T) {
	as := newTestServer(t, "ana")
	base := as("").url
	get := func(path, lang string) (int, string) {
		req, _ := http.NewRequest("GET", base+path, nil)
		if lang != "" {
			req.Header.Set("Accept-Language", lang)
		}
		res, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer res.Body.Close()
		b, _ := io.ReadAll(res.Body)
		return res.StatusCode, string(b)
	}
	code, body := get("/join/abcdefgh23", "")
	if code != 200 || !strings.Contains(body, `href="easylife://join/abcdefgh23"`) || !strings.Contains(body, "Abrir no EasyLife") {
		t.Fatalf("page: %d %s", code, body)
	}
	if _, body := get("/join/abcdefgh23", "en-GB,en;q=0.8"); !strings.Contains(body, "Open in EasyLife") {
		t.Fatalf("english page: %s", body)
	}
	if code, _ := get("/join/Bad%20code", ""); code != 404 {
		t.Fatalf("bad code: %d", code)
	}
}
