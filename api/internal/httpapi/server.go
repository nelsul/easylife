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
	Stock    *usecase.Stock
	Receipts *usecase.Receipts
	Push     *usecase.Push
	Recipes  *usecase.Recipes
	Status   *usecase.Status
	Prices   *usecase.Prices
	// Hub passes changes to the apps that have a house open; it is also Stock's Events.
	Hub *Hub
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
			r.Post("/me/devices", s.handleAddDevice)
			r.Delete("/me/devices/{token}", s.handleRemoveDevice)

			// Recipes: the base, the house's suggestions, and the admins' review.
			r.Get("/recipes", s.handleListRecipes)
			r.Post("/recipes", s.handleCreateRecipe)
			r.Get("/recipes/review", s.handleRecipeQueue)
			r.Get("/recipes/admins", s.handleRecipeAdmins)
			r.Post("/recipes/admins", s.handleAddRecipeAdmin)
			r.Delete("/recipes/admins/{userId}", s.handleRemoveRecipeAdmin)
			r.Get("/recipes/{id}", s.handleGetRecipe)
			r.Put("/recipes/{id}", s.handleUpdateRecipe)
			r.Delete("/recipes/{id}", s.handleDeleteRecipe)
			r.Post("/recipes/{id}/approve", s.handleApproveRecipe)
			r.Post("/recipes/{id}/decline", s.handleDeclineRecipe)
			r.Post("/recipes/{id}/photos", s.handleAddRecipePhoto)
			r.Get("/recipes/{id}/photos/{photoId}", s.handleRecipePhoto)
			r.Delete("/recipes/{id}/photos/{photoId}", s.handleDeleteRecipePhoto)
			r.Get("/houses/{id}/recipes/suggestions", s.handleRecipeSuggestions)
			r.Get("/houses/{id}/list/prices", s.handleListPrices)

			// Food status: photos friends see for 24 hours.
			r.Get("/status", s.handleStatusFeed)
			r.Post("/status", s.handlePostStatus)
			r.Get("/status/audience", s.handleGetAudience)
			r.Put("/status/audience", s.handleSetAudience)
			r.Get("/status/{id}/photo", s.handleStatusPhoto)
			r.Post("/status/{id}/seen", s.handleStatusSeen)
			r.Put("/status/{id}/reaction", s.handleStatusReaction)
			r.Post("/status/{id}/replies", s.handleStatusReply)
			r.Get("/status/{id}/activity", s.handleStatusActivity)
			r.Delete("/status/{id}", s.handleDeleteStatus)
			r.Post("/houses/{id}/recipes/generate", s.handleGenerateRecipe)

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

			// Live changes to a house (Server-Sent Events).
			r.Get("/houses/{id}/events", s.handleEvents)

			// Places, stock and the shopping list. Any member changes them.
			r.Get("/houses/{id}/locations", s.handleLocations)
			r.Post("/houses/{id}/locations", s.handleAddLocation)
			r.Patch("/houses/{id}/locations/{locationId}", s.handleRenameLocation)
			r.Delete("/houses/{id}/locations/{locationId}", s.handleDeleteLocation)
			r.Get("/houses/{id}/stock", s.handleStock)
			r.Post("/houses/{id}/stock", s.handleAddStock)
			r.Post("/houses/{id}/stock/photo", s.handleStockPhoto)
			r.Post("/houses/{id}/stock/batch", s.handleAddManyStock)
			r.Put("/houses/{id}/stock/{itemId}", s.handleUpdateStock)
			r.Delete("/houses/{id}/stock/{itemId}", s.handleDeleteStock)
			r.Post("/houses/{id}/stock/{itemId}/low", s.handleMarkLow)
			r.Post("/houses/{id}/stock/{itemId}/to-list", s.handleStockToList)
			r.Get("/houses/{id}/list", s.handleList)
			r.Post("/houses/{id}/list", s.handleAddToList)
			r.Post("/houses/{id}/list/finish", s.handleFinishShopping)
			r.Put("/houses/{id}/list/{itemId}", s.handleUpdateListItem)
			r.Delete("/houses/{id}/list/{itemId}", s.handleDeleteListItem)
			r.Post("/houses/{id}/list/{itemId}/cart", s.handleSetInCart)
			r.Post("/houses/{id}/photos", s.handleAddPhoto)
			r.Get("/houses/{id}/photos/{photoId}", s.handlePhoto)

			// Receipts: read, reviewed, confirmed into purchases; prices and spending.
			r.Post("/houses/{id}/receipts/photo", s.handleReadReceiptPhoto)
			r.Post("/houses/{id}/receipts/nfce", s.handleReadNFCe)
			r.Get("/houses/{id}/receipts", s.handleDrafts)
			r.Get("/houses/{id}/receipts/{draftId}", s.handleDraft)
			r.Get("/houses/{id}/receipts/{draftId}/photo", s.handleDraftPhoto)
			r.Post("/houses/{id}/receipts/{draftId}/confirm", s.handleConfirmDraft)
			r.Delete("/houses/{id}/receipts/{draftId}", s.handleDiscardDraft)
			r.Get("/houses/{id}/purchases", s.handlePurchases)
			r.Get("/houses/{id}/purchases/{purchaseId}", s.handlePurchase)
			r.Get("/houses/{id}/prices", s.handleProducts)
			r.Get("/houses/{id}/prices/history", s.handlePriceHistory)
			r.Get("/houses/{id}/spending", s.handleSpending)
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
	ID           string    `json:"id"`
	Name         string    `json:"name"`
	Role         string    `json:"role"`
	MemberCount  int       `json:"member_count"`
	CreatedAt    time.Time `json:"created_at"`
	ExpiringDays int       `json:"expiring_days"`
}

func house(h domain.House) houseJSON {
	return houseJSON{ID: h.ID, Name: h.Name, Role: string(h.Role), MemberCount: h.MemberCount, CreatedAt: h.CreatedAt, ExpiringDays: h.ExpiringDays}
}

type memberJSON struct {
	personJSON
	Role     string    `json:"role"`
	JoinedAt time.Time `json:"joined_at"`
}
