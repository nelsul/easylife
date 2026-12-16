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
	"sync"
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

func (f fakeAccounts) ByID(_ context.Context, id string) (*domain.Account, error) {
	for _, a := range f {
		if a.ID == id {
			return a, nil
		}
	}
	return nil, nil
}

// Friends: everyone is friends with everyone, except "zoe", who has no friends.
func (f fakeAccounts) Friends(ctx context.Context, id string) ([]domain.Account, error) {
	me, _ := f.ByID(ctx, id)
	var out []domain.Account
	for _, a := range f {
		if me != nil && a.ID != id && me.Handle != "zoe" && a.Handle != "zoe" {
			out = append(out, *a)
		}
	}
	return out, nil
}

func (f fakeAccounts) AreFriends(ctx context.Context, a, b string) (bool, error) {
	list, _ := f.Friends(ctx, a)
	for _, x := range list {
		if x.ID == b {
			return true, nil
		}
	}
	return false, nil
}

// account is a test person's account id.
func (f fakeAccounts) account(handle string) string { return f["tok-"+handle].ID }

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

type testServer struct {
	as       func(handle string) client
	accounts fakeAccounts
	joining  *usecase.Joining
	stock    *usecase.Stock
	photos   *fakePhotos
	reader   *fakeReader
	nfce     *fakeNFCe
	receipts *usecase.Receipts
	sender   *fakeSender
	cook     *fakeCook
	status   *usecase.Status
	db       *pgxpool.Pool
}

// fakeImages stands in for the WebP encoder (tested in adapter/imaging): each size is the photo
// with the size it was asked for appended, so tests can tell them apart.
type fakeImages struct{}

func (fakeImages) Fit(photo []byte, sides ...int) ([]usecase.Picture, error) {
	out := make([]usecase.Picture, len(sides))
	for i, side := range sides {
		out[i] = usecase.Picture{Data: append(append([]byte{}, photo...), fmt.Sprint(side)...), ContentType: "image/webp", Width: side, Height: side}
	}
	return out, nil
}

// fakeCook answers the recipe it holds, and keeps the idea it got.
type fakeCook struct {
	idea   usecase.RecipeIdea
	recipe domain.RecipeFields
}

func (f *fakeCook) GenerateRecipe(_ context.Context, idea usecase.RecipeIdea) (domain.RecipeFields, error) {
	f.idea = idea
	return f.recipe, nil
}

// syncNotifier delivers at once, so tests see the pushes without waiting for the queue.
type syncNotifier struct{ p *usecase.Push }

func (n syncNotifier) Notify(users []string, notice domain.Notice) {
	n.p.Deliver(context.Background(), users, notice)
}

// fakeSender records the pushes; the token "gone…" answers as an uninstalled app.
type fakeSender struct {
	mu   sync.Mutex
	sent []sentPush
}

type sentPush struct {
	Token  string
	Notice domain.Notice
}

func (f *fakeSender) Send(_ context.Context, d domain.Device, n domain.Notice) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	if strings.HasPrefix(d.Token, "0000") {
		return domain.ErrDeviceGone
	}
	f.sent = append(f.sent, sentPush{d.Token, n})
	return nil
}

// take returns the pushes sent since the last take.
func (f *fakeSender) take() []sentPush {
	f.mu.Lock()
	defer f.mu.Unlock()
	out := f.sent
	f.sent = nil
	return out
}

// receiptsNow sets the receipts' clock.
func (ts *testServer) receiptsNow(t time.Time) { ts.receipts.Now = func() time.Time { return t } }

// fakeReader stands in for the AI: it answers read, whatever the photo or text.
type fakeReader struct {
	read  domain.ReceiptRead
	seen  []domain.StockSuggestion
	err   error
	hints usecase.Hints
}

func (f *fakeReader) ReadPhoto(_ context.Context, _ []byte, h usecase.Hints) (domain.ReceiptRead, error) {
	f.hints = h
	return f.read, f.err
}

func (f *fakeReader) ReadStockPhoto(_ context.Context, _ []byte, h usecase.Hints) ([]domain.StockSuggestion, error) {
	f.hints = h
	return f.seen, f.err
}

func (f *fakeReader) ReadText(_ context.Context, _ string, h usecase.Hints) (domain.ReceiptRead, error) {
	f.hints = h
	return f.read, f.err
}

// fakeNFCe answers a page for any link with the key "key".
type fakeNFCe struct{ key string }

func (f *fakeNFCe) Fetch(_ context.Context, url string) (string, string, error) {
	if !strings.Contains(url, "sefaz") {
		return "", "", domain.ErrNFCeState
	}
	return "NFC-e page text", f.key, nil
}

// fakePhotos keeps pictures in memory; their links point at a made-up host.
type fakePhotos struct {
	mu   sync.Mutex
	data map[string][]byte
}

func (f *fakePhotos) Put(_ context.Context, key string, data []byte, _ string) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.data[key] = data
	return nil
}

func (f *fakePhotos) URL(_ context.Context, key string) (string, error) {
	return "https://photos.example.test/" + key, nil
}

func (f *fakePhotos) Delete(_ context.Context, key string) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	delete(f.data, key)
	return nil
}

func newTestServer(t *testing.T, handles ...string) func(handle string) client {
	return newTestServerWith(t, handles...).as
}

func newTestServerWith(t *testing.T, handles ...string) *testServer {
	db := testDB(t)
	accounts := newFakeAccounts(handles...)
	users := &postgres.Users{DB: db}
	houses := &postgres.Houses{DB: db}
	sender := &fakeSender{}
	push := usecase.NewPush(&postgres.Devices{DB: db}, sender, slog.New(slog.NewTextHandler(io.Discard, nil)))
	notifier := syncNotifier{push}
	joining := &usecase.Joining{Houses: houses, Joins: &postgres.Joins{DB: db}, Accounts: accounts, Users: users, Notify: notifier}
	hub := NewHub()
	photos := &fakePhotos{data: map[string][]byte{}}
	stockRepo := &postgres.Stock{DB: db}
	reader := &fakeReader{}
	stock := &usecase.Stock{Houses: houses, Repo: stockRepo, Events: hub, Photos: photos, Images: fakeImages{}, Reader: reader, Notify: notifier}
	nfce := &fakeNFCe{}
	receipts := &usecase.Receipts{Houses: houses, Repo: &postgres.Receipts{DB: db}, Stock: stockRepo, Reader: reader, NFCe: nfce, Photos: photos, Events: hub}
	cook := &fakeCook{}
	recipes := &usecase.Recipes{Repo: &postgres.Recipes{DB: db}, Houses: houses, Stock: stockRepo, Photos: photos, Images: fakeImages{}, AI: cook, ConfigAdmins: []string{"ana"}, Notify: notifier}
	status := &usecase.Status{Repo: &postgres.Status{DB: db}, Accounts: accounts, Photos: photos, Images: fakeImages{}, Recipes: recipes, Notify: notifier}
	s := &Server{
		Status:    status,
		Prices:    &usecase.Prices{Houses: houses, Stock: stockRepo, Repo: &postgres.Prices{DB: db}},
		Recipes:   recipes,
		Receipts:  receipts,
		Push:      push,
		Stock:     stock,
		Hub:       hub,
		Sessions:  &usecase.Sessions{Accounts: accounts, Users: users},
		Houses:    &usecase.Houses{Repo: houses},
		Joining:   joining,
		PublicURL: "https://easylife.example.test",
		Log:       slog.New(slog.NewTextHandler(io.Discard, nil)),
	}
	srv := httptest.NewServer(s.Handler())
	t.Cleanup(srv.Close)
	return &testServer{accounts: accounts, joining: joining, stock: stock, photos: photos, reader: reader, nfce: nfce, receipts: receipts, sender: sender, cook: cook, status: status, db: db, as: func(handle string) client {
		c := client{t: t, url: srv.URL}
		if handle != "" {
			c.token = "tok-" + handle
		}
		return c
	}}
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

func decode(res *http.Response, out any) error { return json.NewDecoder(res.Body).Decode(out) }
