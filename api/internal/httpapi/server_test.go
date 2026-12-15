package httpapi

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"math/rand/v2"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/adapter/postgres"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// These tests run the API against a real Postgres they may create databases in
// (TEST_DATABASE_URL); without it they are skipped. Locally, with docker-compose.dev.yml up:
//
//	TEST_DATABASE_URL=postgres://easylife:easylife@127.0.0.1:5439/easylife go test ./...
func testDB(t *testing.T) *pgxpool.Pool {
	t.Helper()
	url := os.Getenv("TEST_DATABASE_URL")
	if url == "" {
		t.Skip("TEST_DATABASE_URL not set")
	}
	ctx := context.Background()
	admin, err := pgxpool.New(ctx, url)
	if err != nil {
		t.Fatal(err)
	}
	name := fmt.Sprintf("easylife_test_%d", rand.Uint32())
	if _, err := admin.Exec(ctx, `CREATE DATABASE `+name); err != nil {
		t.Fatal(err)
	}
	cfg, err := pgxpool.ParseConfig(url)
	if err != nil {
		t.Fatal(err)
	}
	cfg.ConnConfig.Database = name
	db, err := pgxpool.NewWithConfig(ctx, cfg)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() {
		db.Close()
		_, _ = admin.Exec(context.Background(), `DROP DATABASE `+name+` WITH (FORCE)`)
		admin.Close()
	})
	if err := postgres.Migrate(ctx, db, slog.New(slog.NewTextHandler(io.Discard, nil))); err != nil {
		t.Fatal(err)
	}
	return db
}

// fakeAccounts stands in for the account service: tokens are "tok-<handle>", as for the local
// account service's test people.
type fakeAccounts map[string]*domain.Account

func newFakeAccounts(handles ...string) fakeAccounts {
	f := fakeAccounts{}
	for i, h := range handles {
		f["tok-"+h] = &domain.Account{ID: fmt.Sprintf("00000000-0000-4000-8000-%012d", i+1), Email: h + "@example.test",
			Name: strings.ToUpper(h[:1]) + h[1:], Handle: h, UpdatedAt: time.Unix(1, 0)}
	}
	return f
}

func (f fakeAccounts) Session(_ context.Context, token string) (*domain.Account, error) {
	return f[token], nil
}
func (f fakeAccounts) Forget(string) {}

type client struct {
	t     *testing.T
	url   string
	token string
	lang  string
}

func (c client) do(method, path string, body, out any) int {
	c.t.Helper()
	var rd io.Reader
	if body != nil {
		b, _ := json.Marshal(body)
		rd = bytes.NewReader(b)
	}
	req, _ := http.NewRequest(method, c.url+path, rd)
	if c.token != "" {
		req.Header.Set("Authorization", "Bearer "+c.token)
	}
	if c.lang != "" {
		req.Header.Set("Accept-Language", c.lang)
	}
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		c.t.Fatal(err)
	}
	defer res.Body.Close()
	if out != nil {
		_ = json.NewDecoder(res.Body).Decode(out)
	}
	return res.StatusCode
}

func newTestServer(t *testing.T, handles ...string) func(handle string) client {
	db := testDB(t)
	s := &Server{
		Sessions: &usecase.Sessions{Accounts: newFakeAccounts(handles...), Users: &postgres.Users{DB: db}},
		Houses:   &usecase.Houses{Repo: &postgres.Houses{DB: db}},
		Log:      slog.New(slog.NewTextHandler(io.Discard, nil)),
	}
	srv := httptest.NewServer(s.Handler())
	t.Cleanup(srv.Close)
	return func(handle string) client {
		c := client{t: t, url: srv.URL}
		if handle != "" {
			c.token = "tok-" + handle
		}
		return c
	}
}

func TestHouses(t *testing.T) {
	as := newTestServer(t, "ana", "bruno")
	ana, bruno := as("ana"), as("bruno")

	if code := as("").do("GET", "/api/houses", nil, nil); code != 401 {
		t.Fatalf("no session: %d", code)
	}
	var me personJSON
	if code := ana.do("GET", "/api/me", nil, &me); code != 200 || me.Handle != "ana" || me.ID == "" {
		t.Fatalf("me: %d %+v", code, me)
	}

	var h houseJSON
	if code := ana.do("POST", "/api/houses", houseInput{Name: " Apartment "}, &h); code != 201 || h.Name != "Apartment" || h.Role != "owner" || h.MemberCount != 1 {
		t.Fatalf("create: %d %+v", code, h)
	}
	var list struct{ Houses []houseJSON }
	if code := ana.do("GET", "/api/houses", nil, &list); code != 200 || len(list.Houses) != 1 || list.Houses[0].ID != h.ID {
		t.Fatalf("list: %d %+v", code, list)
	}

	// Someone who isn't in the house gets the same 404 as for a house that doesn't exist.
	var e struct{ Error, Code string }
	if code := bruno.do("GET", "/api/houses/"+h.ID, nil, &e); code != 404 || e.Code != "not_found" || e.Error != "Não encontrado." {
		t.Fatalf("outsider: %d %+v", code, e)
	}
	if code := bruno.do("GET", "/api/houses/not-a-uuid", nil, nil); code != 404 {
		t.Fatalf("bad id: %d", code)
	}
	if code := bruno.do("GET", "/api/houses/"+h.ID+"/members", nil, nil); code != 404 {
		t.Fatalf("outsider members: %d", code)
	}

	// Messages follow Accept-Language, Portuguese by default.
	en := ana
	en.lang = "en-US,en;q=0.9"
	if code := en.do("POST", "/api/houses", houseInput{Name: ""}, &e); code != 400 || e.Code != "house_name" || !strings.HasPrefix(e.Error, "Give the house") {
		t.Fatalf("english error: %d %+v", code, e)
	}
	if code := ana.do("POST", "/api/houses", houseInput{Name: ""}, &e); code != 400 || !strings.HasPrefix(e.Error, "Dê um nome") {
		t.Fatalf("portuguese error: %d %+v", code, e)
	}

	if code := ana.do("PATCH", "/api/houses/"+h.ID, houseInput{Name: "Beach house"}, &h); code != 200 || h.Name != "Beach house" {
		t.Fatalf("rename: %d %+v", code, h)
	}
	var members struct{ Members []memberJSON }
	if code := ana.do("GET", "/api/houses/"+h.ID+"/members", nil, &members); code != 200 || len(members.Members) != 1 || members.Members[0].Role != "owner" {
		t.Fatalf("members: %d %+v", code, members)
	}
	if code := ana.do("DELETE", "/api/houses/"+h.ID+"/members/"+me.ID, nil, &e); code != 409 || e.Code != "owner_cannot_leave" {
		t.Fatalf("owner leaves: %d %+v", code, e)
	}
	if code := ana.do("DELETE", "/api/houses/"+h.ID, nil, nil); code != 204 {
		t.Fatalf("delete: %d", code)
	}
	if code := ana.do("GET", "/api/houses/"+h.ID, nil, nil); code != 404 {
		t.Fatalf("after delete: %d", code)
	}
}
