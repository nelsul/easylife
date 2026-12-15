package usecase

import (
	"context"
	"fmt"

	"github.com/nelsul/easylife/api/internal/domain"
)

// Sessions turns a session token into the local user behind it.
type Sessions struct {
	Accounts AccountDirectory
	Users    UserRepository
}

// Authenticate returns the user behind a token: domain.ErrUnauthenticated when there is none,
// domain.ErrAccountsUnavailable when the account service can't be asked.
func (s *Sessions) Authenticate(ctx context.Context, token string) (domain.User, error) {
	if token == "" {
		return domain.User{}, domain.ErrUnauthenticated
	}
	acc, err := s.Accounts.Session(ctx, token)
	if err != nil {
		return domain.User{}, fmt.Errorf("%w: %v", domain.ErrAccountsUnavailable, err)
	}
	if acc == nil {
		return domain.User{}, domain.ErrUnauthenticated
	}
	return s.Users.Link(ctx, *acc)
}

// Forget drops the cached session, so a logout reaches EasyLife at once.
func (s *Sessions) Forget(token string) {
	if token != "" {
		s.Accounts.Forget(token)
	}
}
