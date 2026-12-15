package usecase

import (
	"context"
	"errors"
	"fmt"
	"testing"

	"github.com/nelsul/easylife/api/internal/domain"
)

// memHouses is an in-memory HouseRepository, for the rules alone.
type memHouses struct {
	names   map[string]string                 // house → name
	members map[string]map[string]domain.Role // house → user → role
	next    int
}

func newMemHouses() *memHouses {
	return &memHouses{names: map[string]string{}, members: map[string]map[string]domain.Role{}}
}

func (m *memHouses) Create(_ context.Context, name, ownerID string) (domain.House, error) {
	m.next++
	id := fmt.Sprintf("h%d", m.next)
	m.names[id] = name
	m.members[id] = map[string]domain.Role{ownerID: domain.RoleOwner}
	return domain.House{ID: id, Name: name, Role: domain.RoleOwner, MemberCount: 1}, nil
}

func (m *memHouses) ListForUser(ctx context.Context, userID string) ([]domain.House, error) {
	var out []domain.House
	for id := range m.names {
		if h, err := m.GetForUser(ctx, id, userID); err == nil {
			out = append(out, h)
		}
	}
	return out, nil
}

func (m *memHouses) GetForUser(_ context.Context, houseID, userID string) (domain.House, error) {
	role, ok := m.members[houseID][userID]
	if !ok {
		return domain.House{}, domain.ErrNotFound
	}
	return domain.House{ID: houseID, Name: m.names[houseID], Role: role, MemberCount: len(m.members[houseID])}, nil
}

func (m *memHouses) Rename(_ context.Context, houseID, name string) error {
	m.names[houseID] = name
	return nil
}

func (m *memHouses) SetExpiringDays(context.Context, string, int) error { return nil }

func (m *memHouses) Delete(_ context.Context, houseID string) error {
	delete(m.names, houseID)
	delete(m.members, houseID)
	return nil
}

func (m *memHouses) Members(_ context.Context, houseID string) ([]domain.Member, error) {
	var out []domain.Member
	for u, r := range m.members[houseID] {
		out = append(out, domain.Member{User: domain.User{ID: u}, Role: r})
	}
	return out, nil
}

func (m *memHouses) RemoveMember(_ context.Context, houseID, userID string) error {
	if _, ok := m.members[houseID][userID]; !ok {
		return domain.ErrNotFound
	}
	delete(m.members[houseID], userID)
	return nil
}

func (m *memHouses) join(houseID, userID string) { m.members[houseID][userID] = domain.RoleMember }

func TestHouseRules(t *testing.T) {
	ctx := context.Background()
	repo := newMemHouses()
	h := &Houses{Repo: repo}

	if _, err := h.Create(ctx, "ana", "   "); err != domain.ErrHouseName {
		t.Fatalf("empty name: %v", err)
	}
	house, err := h.Create(ctx, "ana", "  Apartment ")
	if err != nil || house.Name != "Apartment" || house.Role != domain.RoleOwner {
		t.Fatalf("create: %+v %v", house, err)
	}
	repo.join(house.ID, "bruno")

	// Someone outside the house sees nothing.
	if _, err := h.Get(ctx, "carla", house.ID); err != domain.ErrNotFound {
		t.Fatalf("outsider get: %v", err)
	}
	if _, err := h.Members(ctx, "carla", house.ID); err != domain.ErrNotFound {
		t.Fatalf("outsider members: %v", err)
	}
	// Members can't rename, delete or remove others; the owner can.
	if _, err := h.Rename(ctx, "bruno", house.ID, "Beach house"); err != domain.ErrOwnerOnly {
		t.Fatalf("member rename: %v", err)
	}
	if err := h.Delete(ctx, "bruno", house.ID); err != domain.ErrOwnerOnly {
		t.Fatalf("member delete: %v", err)
	}
	if err := h.RemoveMember(ctx, "bruno", house.ID, "ana"); err != domain.ErrOwnerOnly {
		t.Fatalf("member removes owner: %v", err)
	}
	if got, err := h.Rename(ctx, "ana", house.ID, "Beach house"); err != nil || got.Name != "Beach house" {
		t.Fatalf("owner rename: %+v %v", got, err)
	}
	// The owner can't leave; a member can.
	if err := h.RemoveMember(ctx, "ana", house.ID, "ana"); err != domain.ErrOwnerCannotLeave {
		t.Fatalf("owner leaves: %v", err)
	}
	if err := h.RemoveMember(ctx, "bruno", house.ID, "bruno"); err != nil {
		t.Fatalf("member leaves: %v", err)
	}
	if _, err := h.Get(ctx, "bruno", house.ID); err != domain.ErrNotFound {
		t.Fatalf("after leaving: %v", err)
	}
	if err := h.Delete(ctx, "ana", house.ID); err != nil {
		t.Fatalf("owner delete: %v", err)
	}
}

type stubAccounts struct {
	acc *domain.Account
	err error
}

func (s stubAccounts) Session(context.Context, string) (*domain.Account, error)  { return s.acc, s.err }
func (s stubAccounts) Forget(string)                                             {}
func (s stubAccounts) ByID(context.Context, string) (*domain.Account, error)     { return nil, nil }
func (s stubAccounts) Friends(context.Context, string) ([]domain.Account, error) { return nil, nil }
func (s stubAccounts) AreFriends(context.Context, string, string) (bool, error)  { return false, nil }

type stubUsers struct{}

func (stubUsers) Link(_ context.Context, acc domain.Account) (domain.User, error) {
	return domain.User{ID: "u-" + acc.ID, AccountID: acc.ID}, nil
}

func TestAuthenticate(t *testing.T) {
	ctx := context.Background()
	ok := &Sessions{Accounts: stubAccounts{acc: &domain.Account{ID: "a1"}}, Users: stubUsers{}}
	if u, err := ok.Authenticate(ctx, "tok"); err != nil || u.ID != "u-a1" {
		t.Fatalf("known session: %+v %v", u, err)
	}
	if _, err := ok.Authenticate(ctx, ""); err != domain.ErrUnauthenticated {
		t.Fatalf("no token: %v", err)
	}
	unknown := &Sessions{Accounts: stubAccounts{}, Users: stubUsers{}}
	if _, err := unknown.Authenticate(ctx, "tok"); err != domain.ErrUnauthenticated {
		t.Fatalf("unknown session: %v", err)
	}
	down := &Sessions{Accounts: stubAccounts{err: errors.New("down")}, Users: stubUsers{}}
	if _, err := down.Authenticate(ctx, "tok"); !errors.Is(err, domain.ErrAccountsUnavailable) {
		t.Fatalf("service down: %v", err)
	}
}
