// Package accounts asks the shared account service (accounts.nelsul.com, github.com/nelsul/accounts)
// whose session a token is, on its internal API. People log in, edit their profile and make
// friends there; the apps talk to it directly for that.
package accounts

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// sessionCacheTTL is how long a session is trusted without asking again. A logout takes at most
// this long to reach EasyLife, unless the app calls /api/session/forget first.
const sessionCacheTTL = time.Minute

// Client is the usecase.AccountDirectory over the account service's internal API.
type Client struct {
	base, token string
	http        *http.Client

	mu       sync.Mutex
	sessions map[string]cached // by the token's hash: the token itself is never kept
}

type cached struct {
	account *domain.Account
	until   time.Time
}

// New makes a client for the internal API at base, which answers to the shared token.
func New(base, token string) *Client {
	return &Client{
		base:     strings.TrimRight(base, "/"),
		token:    token,
		http:     &http.Client{Timeout: 5 * time.Second},
		sessions: map[string]cached{},
	}
}

// account is the internal API's shape of a person.
type account struct {
	ID        string    `json:"id"`
	Email     string    `json:"email"`
	Name      string    `json:"name"`
	Handle    string    `json:"handle"`
	AvatarURL string    `json:"avatar_url"`
	UpdatedAt time.Time `json:"updated_at"`
}

func (c *Client) Session(ctx context.Context, token string) (*domain.Account, error) {
	if token == "" {
		return nil, nil
	}
	key := hash(token)
	c.mu.Lock()
	hit, ok := c.sessions[key]
	c.mu.Unlock()
	if ok && time.Now().Before(hit.until) {
		return hit.account, nil
	}

	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.base+"/internal/session", nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Authorization", "Bearer "+c.token)
	req.Header.Set("X-Session-Token", token)
	res, err := c.http.Do(req)
	if err != nil {
		return nil, fmt.Errorf("accounts session: %w", err)
	}
	defer res.Body.Close()

	var out *domain.Account
	switch res.StatusCode {
	case http.StatusOK:
		var a account
		if err := json.NewDecoder(res.Body).Decode(&a); err != nil {
			return nil, fmt.Errorf("accounts session: %w", err)
		}
		acc := a.domain()
		out = &acc
	case http.StatusUnauthorized:
		// No such session: cached too, so a bad token doesn't hit the service every time.
	default:
		return nil, fmt.Errorf("accounts session: status %d", res.StatusCode)
	}

	c.mu.Lock()
	if len(c.sessions) > 10000 {
		c.sessions = map[string]cached{}
	}
	c.sessions[key] = cached{account: out, until: time.Now().Add(sessionCacheTTL)}
	c.mu.Unlock()
	return out, nil
}

// get asks the internal API for path and decodes a 200 into out; other statuses come back as is.
func (c *Client) get(ctx context.Context, path string, out any) (int, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.base+path, nil)
	if err != nil {
		return 0, err
	}
	req.Header.Set("Authorization", "Bearer "+c.token)
	res, err := c.http.Do(req)
	if err != nil {
		return 0, fmt.Errorf("accounts %s: %w", path, err)
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK {
		return res.StatusCode, nil
	}
	return res.StatusCode, json.NewDecoder(res.Body).Decode(out)
}

func (a account) domain() domain.Account {
	return domain.Account{ID: a.ID, Email: a.Email, Name: a.Name, Handle: a.Handle, AvatarURL: a.AvatarURL, UpdatedAt: a.UpdatedAt}
}

func (c *Client) ByID(ctx context.Context, accountID string) (*domain.Account, error) {
	var a account
	status, err := c.get(ctx, "/internal/accounts/"+url.PathEscape(accountID), &a)
	switch {
	case err != nil:
		return nil, err
	case status == http.StatusNotFound:
		return nil, nil
	case status != http.StatusOK:
		return nil, fmt.Errorf("accounts %s: status %d", accountID, status)
	}
	acc := a.domain()
	return &acc, nil
}

func (c *Client) Friends(ctx context.Context, accountID string) ([]domain.Account, error) {
	var list []account
	status, err := c.get(ctx, "/internal/accounts/"+url.PathEscape(accountID)+"/friends", &list)
	switch {
	case err != nil:
		return nil, err
	case status == http.StatusNotFound:
		return nil, nil
	case status != http.StatusOK:
		return nil, fmt.Errorf("accounts friends: status %d", status)
	}
	out := make([]domain.Account, len(list))
	for i, a := range list {
		out[i] = a.domain()
	}
	return out, nil
}

func (c *Client) AreFriends(ctx context.Context, a, b string) (bool, error) {
	var out struct {
		Friends bool `json:"friends"`
	}
	status, err := c.get(ctx, "/internal/friends?"+url.Values{"a": {a}, "b": {b}}.Encode(), &out)
	switch {
	case err != nil:
		return false, err
	case status == http.StatusBadRequest:
		return false, nil
	case status != http.StatusOK:
		return false, fmt.Errorf("accounts are-friends: status %d", status)
	}
	return out.Friends, nil
}

func (c *Client) Forget(token string) {
	c.mu.Lock()
	delete(c.sessions, hash(token))
	c.mu.Unlock()
}

func hash(s string) string {
	sum := sha256.Sum256([]byte(s))
	return hex.EncodeToString(sum[:])
}
