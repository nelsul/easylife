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
	// ByID is one account, or nil when there is none.
	ByID(ctx context.Context, accountID string) (*domain.Account, error)
	// Friends is everyone the account is friends with.
	Friends(ctx context.Context, accountID string) ([]domain.Account, error)
	// AreFriends tells whether two accounts are friends.
	AreFriends(ctx context.Context, a, b string) (bool, error)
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

// JoinRepository stores invites, join requests and each house's link.
type JoinRepository interface {
	// State is where userID stands with houseID.
	State(ctx context.Context, houseID, userID string) (domain.JoinState, error)
	Invite(ctx context.Context, houseID, userID, invitedBy string) error
	// DeleteInvite and DeleteRequest answer domain.ErrNotFound when there was none.
	DeleteInvite(ctx context.Context, houseID, userID string) error
	Request(ctx context.Context, houseID, userID string) error
	DeleteRequest(ctx context.Context, houseID, userID string) error
	// AddMember makes userID a member and clears their invite and request.
	AddMember(ctx context.Context, houseID, userID string) error
	// Waiting is the house's unanswered invites and requests, oldest first.
	Waiting(ctx context.Context, houseID string) (invites, requests []domain.Waiting, err error)
	// InvitesFor is every unanswered invite userID has, newest first.
	InvitesFor(ctx context.Context, userID string) ([]domain.Invite, error)
	// States is where each account stands with houseID, by account id; missing ones are JoinNone.
	States(ctx context.Context, houseID string, accountIDs []string) (map[string]domain.JoinState, error)
	// Card is what someone outside the house may see of it.
	Card(ctx context.Context, houseID string) (domain.HouseCard, error)
	// SetLink replaces the house's link.
	SetLink(ctx context.Context, houseID string, link domain.Link, createdBy string) error
	// LinkOf is the house's link, or nil when it has none.
	LinkOf(ctx context.Context, houseID string) (*domain.Link, error)
	DeleteLink(ctx context.Context, houseID string) error
	// HouseByCode finds the house of a link code (expired or not), or domain.ErrNotFound.
	HouseByCode(ctx context.Context, code string) (string, domain.Link, error)
}
