// Package apns sends push notifications through Apple's APNs, with a token-based (.p8) key.
// It implements usecase.PushSender.
//
// The words are in the app: a push names a key of the app's String Catalog (loc-key) and its
// arguments, so iOS shows it in the phone's language.
package apns

import (
	"bytes"
	"context"
	"crypto/ecdsa"
	"crypto/rand"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"fmt"
	"io"
	"math/big"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

const (
	productionHost = "https://api.push.apple.com"
	sandboxHost    = "https://api.sandbox.push.apple.com"
)

// Client sends pushes for one app (Topic, its bundle id).
type Client struct {
	key           *ecdsa.PrivateKey
	keyID, teamID string
	Topic         string
	HTTP          *http.Client
	// Hosts can be replaced in tests.
	ProductionHost, SandboxHost string

	mu        sync.Mutex
	jwt       string
	jwtMadeAt time.Time
}

// New reads the .p8 key's PEM text (newlines may be written as \n).
func New(keyPEM, keyID, teamID, topic string) (*Client, error) {
	block, _ := pem.Decode([]byte(strings.ReplaceAll(keyPEM, `\n`, "\n")))
	if block == nil {
		return nil, errors.New("APNS_KEY isn't a PEM key")
	}
	k, err := x509.ParsePKCS8PrivateKey(block.Bytes)
	if err != nil {
		return nil, fmt.Errorf("APNS_KEY: %w", err)
	}
	ec, ok := k.(*ecdsa.PrivateKey)
	if !ok {
		return nil, errors.New("APNS_KEY isn't an EC key")
	}
	return &Client{key: ec, keyID: keyID, teamID: teamID, Topic: topic, HTTP: &http.Client{Timeout: 15 * time.Second},
		ProductionHost: productionHost, SandboxHost: sandboxHost}, nil
}

// token is the provider JWT, made again every 50 minutes (APNs takes one at most an hour old).
func (c *Client) token() (string, error) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.jwt != "" && time.Since(c.jwtMadeAt) < 50*time.Minute {
		return c.jwt, nil
	}
	enc := base64.RawURLEncoding
	head := enc.EncodeToString([]byte(`{"alg":"ES256","kid":"` + c.keyID + `"}`))
	now := time.Now()
	claims := enc.EncodeToString([]byte(fmt.Sprintf(`{"iss":"%s","iat":%d}`, c.teamID, now.Unix())))
	sum := sha256.Sum256([]byte(head + "." + claims))
	r, s, err := ecdsa.Sign(rand.Reader, c.key, sum[:])
	if err != nil {
		return "", err
	}
	c.jwt = head + "." + claims + "." + enc.EncodeToString(append(pad32(r), pad32(s)...))
	c.jwtMadeAt = now
	return c.jwt, nil
}

func pad32(n *big.Int) []byte {
	out := make([]byte, 32)
	n.FillBytes(out)
	return out
}

// Alert is the notice as the app's String Catalog key and its arguments.
func Alert(n domain.Notice) (key string, args []string) {
	switch n.Kind {
	case domain.NoticeInvited:
		return "push.invited", []string{n.Actor, n.House}
	case domain.NoticeJoinRequest:
		return "push.join_request", []string{n.Actor, n.House}
	case domain.NoticeJoinApproved:
		return "push.join_approved", []string{n.House}
	case domain.NoticeRecipeApproved:
		return "push.recipe_approved", []string{n.Recipe}
	case domain.NoticeRecipeDeclined:
		if n.Text == "" {
			return "push.recipe_declined", []string{n.Recipe}
		}
		return "push.recipe_declined.note", []string{n.Recipe, n.Text}
	case domain.NoticeStatusReaction:
		return "push.status_reaction", []string{n.Actor, n.Emoji}
	case domain.NoticeStatusReply:
		return "push.status_reply", []string{n.Actor, n.Text}
	case domain.NoticeExpiring:
		switch len(n.Items) {
		case 0:
			return "", nil
		case 1:
			return "push.expiring.one", []string{n.Items[0], n.House}
		case 2:
			return "push.expiring.two", []string{n.Items[0], n.Items[1], n.House}
		}
		return "push.expiring.many", []string{n.Items[0], n.Items[1], strconv.Itoa(len(n.Items) - 2), n.House}
	}
	return "", nil
}

// Payload is the JSON APNs gets: the alert, the house as the thread, and what the app needs to
// open the right screen.
func Payload(n domain.Notice) ([]byte, error) {
	key, args := Alert(n)
	if key == "" {
		return nil, fmt.Errorf("no words for notice %q", n.Kind)
	}
	aps := map[string]any{"alert": map[string]any{"loc-key": key, "loc-args": args}, "sound": "default"}
	body := map[string]any{"aps": aps, "kind": n.Kind}
	// The thread groups a house's pushes, a recipe's, or a status's; the ids open the screen.
	for _, kv := range [][2]string{{"house_id", n.HouseID}, {"recipe_id", n.RecipeID}, {"post_id", n.PostID}} {
		if kv[1] != "" {
			body[kv[0]] = kv[1]
			if aps["thread-id"] == nil {
				aps["thread-id"] = kv[1]
			}
		}
	}
	return json.Marshal(body)
}

func (c *Client) Send(ctx context.Context, d domain.Device, n domain.Notice) error {
	payload, err := Payload(n)
	if err != nil {
		return err
	}
	jwt, err := c.token()
	if err != nil {
		return err
	}
	host := c.ProductionHost
	if d.Sandbox {
		host = c.SandboxHost
	}
	req, err := http.NewRequestWithContext(ctx, "POST", host+"/3/device/"+d.Token, bytes.NewReader(payload))
	if err != nil {
		return err
	}
	req.Header.Set("authorization", "bearer "+jwt)
	req.Header.Set("apns-topic", c.Topic)
	req.Header.Set("apns-push-type", "alert")
	res, err := c.HTTP.Do(req)
	if err != nil {
		return err
	}
	defer res.Body.Close()
	if res.StatusCode == 200 {
		return nil
	}
	var reason struct{ Reason string }
	body, _ := io.ReadAll(io.LimitReader(res.Body, 1024))
	_ = json.Unmarshal(body, &reason)
	if res.StatusCode == 410 || reason.Reason == "BadDeviceToken" || reason.Reason == "Unregistered" || reason.Reason == "DeviceTokenNotForTopic" {
		return domain.ErrDeviceGone
	}
	return fmt.Errorf("apns %d: %s", res.StatusCode, reason.Reason)
}
