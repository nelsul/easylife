package domain

import "time"

// People join a house in two ways:
//   - the owner invites a friend (from the account service), who accepts or declines;
//   - someone opens the house's link and asks to join, and the owner approves or declines.

// LinkTTL is how long a house's link works. After that the owner makes a new one.
const LinkTTL = 7 * 24 * time.Hour

// JoinState is where someone stands with a house.
type JoinState string

const (
	JoinNone      JoinState = "none"      // not in it, nothing pending
	JoinInvited   JoinState = "invited"   // the owner invited them; they haven't answered
	JoinRequested JoinState = "requested" // they asked through the link; the owner hasn't answered
	JoinMember    JoinState = "member"    // in the house
)

// Link is a house's join link, identified by its code.
type Link struct {
	Code      string
	ExpiresAt time.Time
}

// Expired tells whether the link no longer works at now.
func (l Link) Expired(now time.Time) bool { return !now.Before(l.ExpiresAt) }

// Waiting is someone invited to a house, or asking to join it.
type Waiting struct {
	User      User
	CreatedAt time.Time
}

// HouseCard is what someone outside a house may see of it: on an invite, or behind a link.
type HouseCard struct {
	ID          string
	Name        string
	Owner       User
	MemberCount int
}

// Invite is a house someone was invited to.
type Invite struct {
	House     HouseCard
	InvitedBy User
	CreatedAt time.Time
}

// Friend is one of the owner's friends, with where they stand with the house.
type Friend struct {
	Account Account
	State   JoinState
}

var (
	// ErrNotFriends: only friends (at the account service) can be invited.
	ErrNotFriends = &Error{"not_friends"}
	// ErrAlreadyMember: the person is already in the house.
	ErrAlreadyMember = &Error{"already_member"}
	// ErrLinkExpired: the link is older than LinkTTL, or the owner made a new one.
	ErrLinkExpired = &Error{"link_expired"}
)
