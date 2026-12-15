package usecase

import (
	"context"

	"github.com/nelsul/easylife/api/internal/domain"
)

// Houses is creating houses and managing who is in them.
type Houses struct {
	Repo HouseRepository
}

// Create makes a house owned by the person creating it.
func (h *Houses) Create(ctx context.Context, userID, name string) (domain.House, error) {
	name, err := domain.CleanHouseName(name)
	if err != nil {
		return domain.House{}, err
	}
	return h.Repo.Create(ctx, name, userID)
}

// List is every house the person is in.
func (h *Houses) List(ctx context.Context, userID string) ([]domain.House, error) {
	return h.Repo.ListForUser(ctx, userID)
}

// Get is one house the person is in.
func (h *Houses) Get(ctx context.Context, userID, houseID string) (domain.House, error) {
	return h.Repo.GetForUser(ctx, houseID, userID)
}

// Rename changes a house's name. Only the owner may.
func (h *Houses) Rename(ctx context.Context, userID, houseID, name string) (domain.House, error) {
	house, err := h.owned(ctx, userID, houseID)
	if err != nil {
		return domain.House{}, err
	}
	if name, err = domain.CleanHouseName(name); err != nil {
		return domain.House{}, err
	}
	if err := h.Repo.Rename(ctx, houseID, name); err != nil {
		return domain.House{}, err
	}
	house.Name = name
	return house, nil
}

// SetExpiringDays changes how many days before its expiry date an item counts as expiring.
// Only the owner may.
func (h *Houses) SetExpiringDays(ctx context.Context, userID, houseID string, days int) (domain.House, error) {
	house, err := h.owned(ctx, userID, houseID)
	if err != nil {
		return domain.House{}, err
	}
	if days < 0 || days > domain.ExpiringDaysMax {
		return domain.House{}, domain.ErrExpiringDays
	}
	if err := h.Repo.SetExpiringDays(ctx, houseID, days); err != nil {
		return domain.House{}, err
	}
	house.ExpiringDays = days
	return house, nil
}

// Delete removes a house and everything in it. Only the owner may.
func (h *Houses) Delete(ctx context.Context, userID, houseID string) error {
	if _, err := h.owned(ctx, userID, houseID); err != nil {
		return err
	}
	return h.Repo.Delete(ctx, houseID)
}

// Members is everyone in a house the person is in.
func (h *Houses) Members(ctx context.Context, userID, houseID string) ([]domain.Member, error) {
	if _, err := h.Repo.GetForUser(ctx, houseID, userID); err != nil {
		return nil, err
	}
	return h.Repo.Members(ctx, houseID)
}

// RemoveMember takes someone out of a house. A member may take themself out (leave); the owner
// may take out anyone else. The owner can't leave their own house: they delete it instead.
func (h *Houses) RemoveMember(ctx context.Context, userID, houseID, targetID string) error {
	house, err := h.Repo.GetForUser(ctx, houseID, userID)
	if err != nil {
		return err
	}
	switch {
	case targetID == userID && house.Role == domain.RoleOwner:
		return domain.ErrOwnerCannotLeave
	case targetID != userID && house.Role != domain.RoleOwner:
		return domain.ErrOwnerOnly
	}
	return h.Repo.RemoveMember(ctx, houseID, targetID)
}

func (h *Houses) owned(ctx context.Context, userID, houseID string) (domain.House, error) {
	house, err := h.Repo.GetForUser(ctx, houseID, userID)
	if err != nil {
		return domain.House{}, err
	}
	if house.Role != domain.RoleOwner {
		return domain.House{}, domain.ErrOwnerOnly
	}
	return house, nil
}
