// Package httpapi is the JSON API the apps call (contract: api/API.md). Handlers decode the
// request, call a use case and encode the answer; the rules live in usecase and domain.
package httpapi

import (
	"context"
	"encoding/json"
	"log/slog"
	"net/http"
	"strings"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/go-chi/chi/v5/middleware"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

// Server holds the use cases the handlers call.
type Server struct {
	Sessions *usecase.Sessions
	Houses   *usecase.Houses
	Joining  *usecase.Joining
	// PublicURL is where the API is reached from outside (https://easylife.nelsul.com), for links.
	PublicURL string
	Log       *slog.Logger
}

var errBadRequest = &domain.Error{Code: "bad_request"}

// Handler is every route under /api.
func (s *Server) Handler() http.Handler {
	r := chi.NewRouter()
	r.Use(middleware.RealIP, middleware.Recoverer)
	// The page a house's link opens; it hands the code to the app.
	r.Get("/join/{code}", s.handleJoinPage)
	r.Route("/api", func(r chi.Router) {
		r.Use(middleware.Logger, middleware.Compress(5, "application/json"))
		r.Get("/health", func(w http.ResponseWriter, r *http.Request) { writeJSON(w, 200, map[string]bool{"ok": true}) })
		r.Post("/session/forget", s.handleForgetSession)

		r.Group(func(r chi.Router) {
			r.Use(s.requireUser)
			r.Get("/me", s.handleMe)

			r.Get("/houses", s.handleListHouses)
			r.Post("/houses", s.handleCreateHouse)
			r.Get("/houses/{id}", s.handleGetHouse)
			r.Patch("/houses/{id}", s.handleUpdateHouse)
			r.Delete("/houses/{id}", s.handleDeleteHouse)
			r.Get("/houses/{id}/members", s.handleListMembers)
			r.Delete("/houses/{id}/members/{userId}", s.handleRemoveMember)

			// Joining, owner's side: invites to friends, the link and the requests it brings.
			r.Get("/houses/{id}/friends", s.handleHouseFriends)
			r.Post("/houses/{id}/invites", s.handleInvite)
			r.Delete("/houses/{id}/invites/{userId}", s.handleCancelInvite)
			r.Get("/houses/{id}/waiting", s.handleWaiting)
			r.Post("/houses/{id}/requests/{userId}/approve", s.handleApproveRequest)
			r.Delete("/houses/{id}/requests/{userId}", s.handleDeclineRequest)
			r.Get("/houses/{id}/link", s.handleGetLink)
			r.Post("/houses/{id}/link", s.handleNewLink)
			r.Delete("/houses/{id}/link", s.handleDeleteLink)

			// Joining, the other side: answering invites and asking through a link.
			r.Get("/invites", s.handleMyInvites)
			r.Post("/invites/{houseId}/accept", s.handleAcceptInvite)
			r.Delete("/invites/{houseId}", s.handleDeclineInvite)
			r.Get("/join/{code}", s.handlePreviewJoin)
			r.Post("/join/{code}", s.handleRequestJoin)
			r.Delete("/requests/{houseId}", s.handleWithdrawRequest)
		})
	})
	return r
}

type ctxKey struct{}

// requireUser finds the person behind the session (the account service's token, sent by the
// apps as "Authorization: Bearer").
func (s *Server) requireUser(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		user, err := s.Sessions.Authenticate(r.Context(), bearer(r))
		if err != nil {
			s.writeError(w, r, err)
			return
		}
		next.ServeHTTP(w, r.WithContext(context.WithValue(r.Context(), ctxKey{}, user)))
	})
}

func currentUser(r *http.Request) domain.User { return r.Context().Value(ctxKey{}).(domain.User) }

func bearer(r *http.Request) string {
	if h := r.Header.Get("Authorization"); strings.HasPrefix(h, "Bearer ") {
		return strings.TrimSpace(strings.TrimPrefix(h, "Bearer "))
	}
	return ""
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

// readJSON decodes a JSON body of at most 64 KiB.
func readJSON(r *http.Request, v any) error {
	dec := json.NewDecoder(http.MaxBytesReader(nil, r.Body, 64<<10))
	if err := dec.Decode(v); err != nil {
		return errBadRequest
	}
	return nil
}

// The shapes the apps read. Fields are only ever added: apps on people's phones run older versions.

type personJSON struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	Handle    string `json:"handle"`
	AvatarURL string `json:"avatar_url"`
}

func person(u domain.User) personJSON {
	return personJSON{ID: u.ID, Name: u.Name, Handle: u.Handle, AvatarURL: u.AvatarURL}
}

type houseJSON struct {
	ID          string    `json:"id"`
	Name        string    `json:"name"`
	Role        string    `json:"role"`
	MemberCount int       `json:"member_count"`
	CreatedAt   time.Time `json:"created_at"`
}

func house(h domain.House) houseJSON {
	return houseJSON{ID: h.ID, Name: h.Name, Role: string(h.Role), MemberCount: h.MemberCount, CreatedAt: h.CreatedAt}
}

type memberJSON struct {
	personJSON
	Role     string    `json:"role"`
	JoinedAt time.Time `json:"joined_at"`
}
