// Package usecase holds one type per area of the app, each doing the actions people ask for.
// It declares the ports (interfaces) it needs; the adapters implement them, so an outside
// service (the account service, the database, later the AI provider) can be replaced without
// touching the rules.
package usecase

import (
	"context"

	"github.com/nelsul/easylife/api/internal/domain"
)

// AccountDirectory asks the shared account service whose session a token is.
type AccountDirectory interface {
	// Session returns the account behind a session token, or nil when there is none.
	Session(ctx context.Context, token string) (*domain.Account, error)
	// Forget drops what is cached for a session, after a logout or a profile change.
	Forget(token string)
}

// UserRepository keeps the local copy of each account.
type UserRepository interface {
	// Link returns the local user of an account, creating or refreshing it.
	Link(ctx context.Context, acc domain.Account) (domain.User, error)
}

// HouseRepository stores houses and who is in them.
type HouseRepository interface {
	// Create makes a house with ownerID as its owner.
	Create(ctx context.Context, name, ownerID string) (domain.House, error)
	// ListForUser is every house userID is in, oldest first.
	ListForUser(ctx context.Context, userID string) ([]domain.House, error)
	// GetForUser is one house as userID sees it, or domain.ErrNotFound when they aren't in it.
	GetForUser(ctx context.Context, houseID, userID string) (domain.House, error)
	Rename(ctx context.Context, houseID, name string) error
	Delete(ctx context.Context, houseID string) error
	// Members is everyone in a house, the owner first.
	Members(ctx context.Context, houseID string) ([]domain.Member, error)
	// RemoveMember takes userID out of a house, or answers domain.ErrNotFound.
	RemoveMember(ctx context.Context, houseID, userID string) error
}
