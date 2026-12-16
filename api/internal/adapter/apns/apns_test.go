package apns

import (
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/nelsul/easylife/api/internal/domain"
)

func testKey(t *testing.T) string {
	k, _ := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	der, err := x509.MarshalPKCS8PrivateKey(k)
	if err != nil {
		t.Fatal(err)
	}
	// As the deploy writes it into .env: one line, newlines as \n.
	return strings.ReplaceAll(string(pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der})), "\n", `\n`)
}

func TestAlert(t *testing.T) {
	cases := []struct {
		n    domain.Notice
		key  string
		args []string
	}{
		{domain.Notice{Kind: domain.NoticeInvited, House: "Home", Actor: "Ana"}, "push.invited", []string{"Ana", "Home"}},
		{domain.Notice{Kind: domain.NoticeJoinRequest, House: "Home", Actor: "Bruno"}, "push.join_request", []string{"Bruno", "Home"}},
		{domain.Notice{Kind: domain.NoticeJoinApproved, House: "Home"}, "push.join_approved", []string{"Home"}},
		{domain.Notice{Kind: domain.NoticeExpiring, House: "Home", Items: []string{"Milk"}}, "push.expiring.one", []string{"Milk", "Home"}},
		{domain.Notice{Kind: domain.NoticeRecipeApproved, Recipe: "Cake"}, "push.recipe_approved", []string{"Cake"}},
		{domain.Notice{Kind: domain.NoticeRecipeDeclined, Recipe: "Cake"}, "push.recipe_declined", []string{"Cake"}},
		{domain.Notice{Kind: domain.NoticeRecipeDeclined, Recipe: "Cake", Text: "Amounts"}, "push.recipe_declined.note", []string{"Cake", "Amounts"}},
		{domain.Notice{Kind: domain.NoticeStatusReaction, Actor: "Ana", Emoji: "🔥"}, "push.status_reaction", []string{"Ana", "🔥"}},
		{domain.Notice{Kind: domain.NoticeStatusReply, Actor: "Ana", Text: "Yum"}, "push.status_reply", []string{"Ana", "Yum"}},
		{domain.Notice{Kind: domain.NoticeExpiring, House: "Home", Items: []string{"Milk", "Eggs"}}, "push.expiring.two", []string{"Milk", "Eggs", "Home"}},
		{domain.Notice{Kind: domain.NoticeExpiring, House: "Home", Items: []string{"Milk", "Eggs", "Ham", "Jam"}}, "push.expiring.many", []string{"Milk", "Eggs", "2", "Home"}},
	}
	for _, c := range cases {
		key, args := Alert(c.n)
		if key != c.key || strings.Join(args, "|") != strings.Join(c.args, "|") {
			t.Errorf("%+v: %s %v", c.n, key, args)
		}
	}
	if _, err := Payload(domain.Notice{Kind: domain.NoticeExpiring}); err == nil {
		t.Error("an expiring notice without items has no words")
	}
}

func TestSend(t *testing.T) {
	var got struct {
		path, topic, auth string
		body              map[string]any
	}
	status, reason := 200, ""
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		got.path, got.topic, got.auth = r.URL.Path, r.Header.Get("apns-topic"), r.Header.Get("authorization")
		b, _ := io.ReadAll(r.Body)
		_ = json.Unmarshal(b, &got.body)
		w.WriteHeader(status)
		if reason != "" {
			_, _ = w.Write([]byte(`{"reason":"` + reason + `"}`))
		}
	}))
	defer srv.Close()
	c, err := New(testKey(t), "KEY1234567", "TEAM123456", "com.nelsul.easylife")
	if err != nil {
		t.Fatal(err)
	}
	c.SandboxHost, c.ProductionHost = srv.URL+"/sandbox", srv.URL+"/production"
	n := domain.Notice{Kind: domain.NoticeInvited, HouseID: "h1", House: "Home", Actor: "Ana"}

	if err := c.Send(context.Background(), domain.Device{Token: "abcd", Sandbox: true}, n); err != nil {
		t.Fatal(err)
	}
	if got.path != "/sandbox/3/device/abcd" || got.topic != "com.nelsul.easylife" {
		t.Fatalf("request: %+v", got)
	}
	head, _ := base64.RawURLEncoding.DecodeString(strings.Split(strings.TrimPrefix(got.auth, "bearer "), ".")[0])
	if !strings.Contains(string(head), `"kid":"KEY1234567"`) {
		t.Fatalf("jwt head: %s", head)
	}
	aps := got.body["aps"].(map[string]any)
	if alert := aps["alert"].(map[string]any); alert["loc-key"] != "push.invited" || aps["thread-id"] != "h1" || got.body["house_id"] != "h1" || got.body["kind"] != "invited" {
		t.Fatalf("payload: %+v", got.body)
	}

	_ = c.Send(context.Background(), domain.Device{Token: "abcd"}, n)
	if got.path != "/production/3/device/abcd" {
		t.Fatalf("production host: %s", got.path)
	}
	for _, gone := range []struct {
		status int
		reason string
	}{{410, "Unregistered"}, {400, "BadDeviceToken"}} {
		status, reason = gone.status, gone.reason
		if err := c.Send(context.Background(), domain.Device{Token: "abcd"}, n); !errors.Is(err, domain.ErrDeviceGone) {
			t.Fatalf("%d %s: %v", status, reason, err)
		}
	}
	status, reason = 403, "InvalidProviderToken"
	if err := c.Send(context.Background(), domain.Device{Token: "abcd"}, n); err == nil || errors.Is(err, domain.ErrDeviceGone) {
		t.Fatalf("a bad key isn't the phone's fault: %v", err)
	}
}

func TestPayloadIDs(t *testing.T) {
	b, _ := Payload(domain.Notice{Kind: domain.NoticeStatusReply, PostID: "p1", Actor: "Ana", Text: "Yum"})
	var got map[string]any
	_ = json.Unmarshal(b, &got)
	if got["post_id"] != "p1" || got["house_id"] != nil || got["aps"].(map[string]any)["thread-id"] != "p1" {
		t.Fatalf("payload: %s", b)
	}
}
