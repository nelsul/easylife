package usecase

import (
	"context"
	"crypto/rand"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// Joining is how people get into a house: invites to the owner's friends, which they accept or
// decline, and the house's link, through which people ask to join and the owner approves.
type Joining struct {
	Houses   HouseRepository
	Joins    JoinRepository
	Accounts AccountDirectory
	Users    UserRepository
	// Notify tells people about invites, requests and approvals; nil tells nobody.
	Notify Notifier
	// Now and NewCode are the clock and the link codes; tests replace them.
	Now     func() time.Time
	NewCode func() string
}

func (j *Joining) now() time.Time {
	if j.Now != nil {
		return j.Now()
	}
	return time.Now()
}

func (j *Joining) newCode() string {
	if j.NewCode != nil {
		return j.NewCode()
	}
	return randomCode()
}

// codeAlphabet leaves out look-alikes (0/o, 1/l/i), so a code read aloud or retyped still works.
const codeAlphabet = "abcdefghjkmnpqrstuvwxyz23456789"

// randomCode is 10 characters from codeAlphabet: about 49 bits, plenty for a link that lives a
// week and only leads to a request the owner must approve.
func randomCode() string {
	b := make([]byte, 10)
	_, _ = rand.Read(b)
	for i := range b {
		b[i] = codeAlphabet[int(b[i])%len(codeAlphabet)]
	}
	return string(b)
}

func (j *Joining) owned(ctx context.Context, actor domain.User, houseID string) (domain.House, error) {
	house, err := j.Houses.GetForUser(ctx, houseID, actor.ID)
	if err != nil {
		return domain.House{}, err
	}
	if house.Role != domain.RoleOwner {
		return domain.House{}, domain.ErrOwnerOnly
	}
	return house, nil
}

// Friends is the owner's friends, each with where they stand with the house.
func (j *Joining) Friends(ctx context.Context, actor domain.User, houseID string) ([]domain.Friend, error) {
	if _, err := j.owned(ctx, actor, houseID); err != nil {
		return nil, err
	}
	accounts, err := j.Accounts.Friends(ctx, actor.AccountID)
	if err != nil {
		return nil, err
	}
	ids := make([]string, len(accounts))
	for i, a := range accounts {
		ids[i] = a.ID
	}
	states, err := j.Joins.States(ctx, houseID, ids)
	if err != nil {
		return nil, err
	}
	out := make([]domain.Friend, len(accounts))
	for i, a := range accounts {
		state := states[a.ID]
		if state == "" {
			state = domain.JoinNone
		}
		out[i] = domain.Friend{Account: a, State: state}
	}
	return out, nil
}

// Invite asks one of the owner's friends into the house. Someone who already asked through the
// link is let in at once: both sides want it.
func (j *Joining) Invite(ctx context.Context, actor domain.User, houseID, accountID string) (domain.User, domain.JoinState, error) {
	house, err := j.owned(ctx, actor, houseID)
	if err != nil {
		return domain.User{}, "", err
	}
	acc, err := j.Accounts.ByID(ctx, accountID)
	if err != nil {
		return domain.User{}, "", err
	}
	if acc == nil {
		return domain.User{}, "", domain.ErrNotFound
	}
	friends, err := j.Accounts.AreFriends(ctx, actor.AccountID, acc.ID)
	if err != nil {
		return domain.User{}, "", err
	}
	if !friends {
		return domain.User{}, "", domain.ErrNotFriends
	}
	who, err := j.Users.Link(ctx, *acc)
	if err != nil {
		return domain.User{}, "", err
	}
	state, err := j.Joins.State(ctx, houseID, who.ID)
	if err != nil {
		return domain.User{}, "", err
	}
	switch state {
	case domain.JoinMember:
		return who, "", domain.ErrAlreadyMember
	case domain.JoinRequested:
		return who, domain.JoinMember, j.Joins.AddMember(ctx, houseID, who.ID)
	case domain.JoinInvited:
		return who, domain.JoinInvited, nil
	}
	if err := j.Joins.Invite(ctx, houseID, who.ID, actor.ID); err != nil {
		return who, "", err
	}
	notify(j.Notify, []string{who.ID}, domain.Notice{Kind: domain.NoticeInvited, HouseID: houseID, House: house.Name, Actor: actor.Name})
	return who, domain.JoinInvited, nil
}

// CancelInvite takes back an unanswered invite. Owner only.
func (j *Joining) CancelInvite(ctx context.Context, actor domain.User, houseID, userID string) error {
	if _, err := j.owned(ctx, actor, houseID); err != nil {
		return err
	}
	return j.Joins.DeleteInvite(ctx, houseID, userID)
}

// Waiting is the house's unanswered invites and requests. Owner only.
func (j *Joining) Waiting(ctx context.Context, actor domain.User, houseID string) (invites, requests []domain.Waiting, err error) {
	if _, err := j.owned(ctx, actor, houseID); err != nil {
		return nil, nil, err
	}
	return j.Joins.Waiting(ctx, houseID)
}

// Approve lets in someone who asked through the link. Owner only.
func (j *Joining) Approve(ctx context.Context, actor domain.User, houseID, userID string) error {
	house, err := j.owned(ctx, actor, houseID)
	if err != nil {
		return err
	}
	state, err := j.Joins.State(ctx, houseID, userID)
	if err != nil {
		return err
	}
	if state != domain.JoinRequested {
		return domain.ErrNotFound
	}
	if err := j.Joins.AddMember(ctx, houseID, userID); err != nil {
		return err
	}
	notify(j.Notify, []string{userID}, domain.Notice{Kind: domain.NoticeJoinApproved, HouseID: houseID, House: house.Name})
	return nil
}

// DeclineRequest turns down someone who asked through the link. Owner only.
func (j *Joining) DeclineRequest(ctx context.Context, actor domain.User, houseID, userID string) error {
	if _, err := j.owned(ctx, actor, houseID); err != nil {
		return err
	}
	return j.Joins.DeleteRequest(ctx, houseID, userID)
}

// MyInvites is every house the person was invited to and hasn't answered.
func (j *Joining) MyInvites(ctx context.Context, actor domain.User) ([]domain.Invite, error) {
	return j.Joins.InvitesFor(ctx, actor.ID)
}

// Accept joins a house the person was invited to.
func (j *Joining) Accept(ctx context.Context, actor domain.User, houseID string) (domain.House, error) {
	state, err := j.Joins.State(ctx, houseID, actor.ID)
	if err != nil {
		return domain.House{}, err
	}
	if state != domain.JoinInvited {
		return domain.House{}, domain.ErrNotFound
	}
	if err := j.Joins.AddMember(ctx, houseID, actor.ID); err != nil {
		return domain.House{}, err
	}
	return j.Houses.GetForUser(ctx, houseID, actor.ID)
}

// Decline turns down an invite.
func (j *Joining) Decline(ctx context.Context, actor domain.User, houseID string) error {
	return j.Joins.DeleteInvite(ctx, houseID, actor.ID)
}

// Link is the house's link, or nil when it has none or it expired. Owner only.
func (j *Joining) Link(ctx context.Context, actor domain.User, houseID string) (*domain.Link, error) {
	if _, err := j.owned(ctx, actor, houseID); err != nil {
		return nil, err
	}
	link, err := j.Joins.LinkOf(ctx, houseID)
	if err != nil || link == nil || link.Expired(j.now()) {
		return nil, err
	}
	return link, nil
}

// NewLink makes a new link for the house, valid for domain.LinkTTL. The old one stops working.
// Owner only.
func (j *Joining) NewLink(ctx context.Context, actor domain.User, houseID string) (domain.Link, error) {
	if _, err := j.owned(ctx, actor, houseID); err != nil {
		return domain.Link{}, err
	}
	link := domain.Link{Code: j.newCode(), ExpiresAt: j.now().Add(domain.LinkTTL)}
	return link, j.Joins.SetLink(ctx, houseID, link, actor.ID)
}

// DeleteLink turns the house's link off. Owner only.
func (j *Joining) DeleteLink(ctx context.Context, actor domain.User, houseID string) error {
	if _, err := j.owned(ctx, actor, houseID); err != nil {
		return err
	}
	return j.Joins.DeleteLink(ctx, houseID)
}

// Preview is what someone who opened a link sees: the house's card and where they stand.
func (j *Joining) Preview(ctx context.Context, actor domain.User, code string) (domain.HouseCard, domain.JoinState, error) {
	houseID, link, err := j.Joins.HouseByCode(ctx, code)
	if err == domain.ErrNotFound {
		// A code that was replaced reads the same as one that expired: ask the owner for a new one.
		return domain.HouseCard{}, "", domain.ErrLinkExpired
	} else if err != nil {
		return domain.HouseCard{}, "", err
	}
	state, err := j.Joins.State(ctx, houseID, actor.ID)
	if err != nil {
		return domain.HouseCard{}, "", err
	}
	// Someone already in (or invited) may still look; anyone else needs a link that works.
	if link.Expired(j.now()) && state == domain.JoinNone {
		return domain.HouseCard{}, "", domain.ErrLinkExpired
	}
	card, err := j.Joins.Card(ctx, houseID)
	return card, state, err
}

// RequestJoin asks to join the house of a link. Someone the owner already invited is let in at
// once: both sides want it.
func (j *Joining) RequestJoin(ctx context.Context, actor domain.User, code string) (domain.HouseCard, domain.JoinState, error) {
	card, state, err := j.Preview(ctx, actor, code)
	if err != nil {
		return card, state, err
	}
	switch state {
	case domain.JoinInvited:
		if err := j.Joins.AddMember(ctx, card.ID, actor.ID); err != nil {
			return card, state, err
		}
		card.MemberCount++
		return card, domain.JoinMember, nil
	case domain.JoinNone:
		// Preview has already refused an expired link.
		if err := j.Joins.Request(ctx, card.ID, actor.ID); err != nil {
			return card, state, err
		}
		notify(j.Notify, []string{card.Owner.ID}, domain.Notice{Kind: domain.NoticeJoinRequest, HouseID: card.ID, House: card.Name, Actor: actor.Name})
		return card, domain.JoinRequested, nil
	}
	return card, state, nil
}

// WithdrawRequest takes back the person's own request to join a house.
func (j *Joining) WithdrawRequest(ctx context.Context, actor domain.User, houseID string) error {
	return j.Joins.DeleteRequest(ctx, houseID, actor.ID)
}
