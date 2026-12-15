// Package domain holds EasyLife's entities and rules. It imports nothing outside the standard
// library: no HTTP, SQL, storage or vendor SDK.
package domain

import (
	"strings"
	"time"
	"unicode/utf8"
)

// Account is a person as the shared account service (accounts.nelsul.com) describes them.
type Account struct {
	ID        string
	Email     string
	Name      string
	Handle    string
	AvatarURL string
	UpdatedAt time.Time
}

// User is EasyLife's local copy of an account, so houses and members can point at people.
type User struct {
	ID        string
	AccountID string
	Name      string
	Handle    string
	AvatarURL string
}

// Role is what a person may do in a house.
type Role string

const (
	// RoleOwner created the house: invites and removes people, renames and deletes it.
	RoleOwner Role = "owner"
	// RoleMember edits the stock, the shopping list and receipts.
	RoleMember Role = "member"
)

// House is a home shared by its members, with its own stock, list and spending.
type House struct {
	ID          string
	Name        string
	CreatedAt   time.Time
	Role        Role // the role of the person asking
	MemberCount int
	// ExpiringDays is how many days before its expiry date an item counts as expiring.
	ExpiringDays int
}

// DefaultExpiringDays is a new house's warning before expiry.
const DefaultExpiringDays = 3

// Member is a person in a house.
type Member struct {
	User     User
	Role     Role
	JoinedAt time.Time
}

// HouseNameMax is the longest house name, in characters.
const HouseNameMax = 60

// CleanHouseName trims a house name and checks its length.
func CleanHouseName(name string) (string, error) {
	name = strings.Join(strings.Fields(name), " ")
	if n := utf8.RuneCountInString(name); n == 0 || n > HouseNameMax {
		return "", ErrHouseName
	}
	return name, nil
}
