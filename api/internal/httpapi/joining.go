package httpapi

import (
	"net/http"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/nelsul/easylife/api/internal/domain"
)

type cardJSON struct {
	ID          string     `json:"id"`
	Name        string     `json:"name"`
	Owner       personJSON `json:"owner"`
	MemberCount int        `json:"member_count"`
}

func card(c domain.HouseCard) cardJSON {
	return cardJSON{ID: c.ID, Name: c.Name, Owner: person(c.Owner), MemberCount: c.MemberCount}
}

type waitingJSON struct {
	personJSON
	CreatedAt time.Time `json:"created_at"`
}

func waitingList(list []domain.Waiting) []waitingJSON {
	out := make([]waitingJSON, 0, len(list))
	for _, w := range list {
		out = append(out, waitingJSON{personJSON: person(w.User), CreatedAt: w.CreatedAt})
	}
	return out
}

type linkJSON struct {
	Code      string    `json:"code"`
	URL       string    `json:"url"`
	ExpiresAt time.Time `json:"expires_at"`
}

func (s *Server) link(l domain.Link) linkJSON {
	return linkJSON{Code: l.Code, URL: s.PublicURL + "/join/" + l.Code, ExpiresAt: l.ExpiresAt}
}

func (s *Server) handleHouseFriends(w http.ResponseWriter, r *http.Request) {
	list, err := s.Joining.Friends(r.Context(), currentUser(r), chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type friendJSON struct {
		AccountID string `json:"account_id"`
		Name      string `json:"name"`
		Handle    string `json:"handle"`
		AvatarURL string `json:"avatar_url"`
		State     string `json:"state"`
	}
	out := make([]friendJSON, 0, len(list))
	for _, f := range list {
		out = append(out, friendJSON{AccountID: f.Account.ID, Name: f.Account.Name, Handle: f.Account.Handle, AvatarURL: f.Account.AvatarURL, State: string(f.State)})
	}
	writeJSON(w, 200, map[string]any{"friends": out})
}

func (s *Server) handleInvite(w http.ResponseWriter, r *http.Request) {
	var in struct {
		AccountID string `json:"account_id"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	who, state, err := s.Joining.Invite(r.Context(), currentUser(r), chi.URLParam(r, "id"), in.AccountID)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]any{"person": person(who), "state": state})
}

func (s *Server) handleCancelInvite(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Joining.CancelInvite(r.Context(), currentUser(r), chi.URLParam(r, "id"), chi.URLParam(r, "userId")))
}

func (s *Server) handleWaiting(w http.ResponseWriter, r *http.Request) {
	invites, requests, err := s.Joining.Waiting(r.Context(), currentUser(r), chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]any{"invites": waitingList(invites), "requests": waitingList(requests)})
}

func (s *Server) handleApproveRequest(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Joining.Approve(r.Context(), currentUser(r), chi.URLParam(r, "id"), chi.URLParam(r, "userId")))
}

func (s *Server) handleDeclineRequest(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Joining.DeclineRequest(r.Context(), currentUser(r), chi.URLParam(r, "id"), chi.URLParam(r, "userId")))
}

func (s *Server) handleGetLink(w http.ResponseWriter, r *http.Request) {
	l, err := s.Joining.Link(r.Context(), currentUser(r), chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	var out *linkJSON
	if l != nil {
		j := s.link(*l)
		out = &j
	}
	writeJSON(w, 200, map[string]any{"link": out})
}

func (s *Server) handleNewLink(w http.ResponseWriter, r *http.Request) {
	l, err := s.Joining.NewLink(r.Context(), currentUser(r), chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, s.link(l))
}

func (s *Server) handleDeleteLink(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Joining.DeleteLink(r.Context(), currentUser(r), chi.URLParam(r, "id")))
}

func (s *Server) handleMyInvites(w http.ResponseWriter, r *http.Request) {
	list, err := s.Joining.MyInvites(r.Context(), currentUser(r))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type inviteJSON struct {
		House     cardJSON   `json:"house"`
		InvitedBy personJSON `json:"invited_by"`
		CreatedAt time.Time  `json:"created_at"`
	}
	out := make([]inviteJSON, 0, len(list))
	for _, inv := range list {
		out = append(out, inviteJSON{House: card(inv.House), InvitedBy: person(inv.InvitedBy), CreatedAt: inv.CreatedAt})
	}
	writeJSON(w, 200, map[string]any{"invites": out})
}

func (s *Server) handleAcceptInvite(w http.ResponseWriter, r *http.Request) {
	h, err := s.Joining.Accept(r.Context(), currentUser(r), chi.URLParam(r, "houseId"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, house(h))
}

func (s *Server) handleDeclineInvite(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Joining.Decline(r.Context(), currentUser(r), chi.URLParam(r, "houseId")))
}

func (s *Server) handlePreviewJoin(w http.ResponseWriter, r *http.Request) {
	c, state, err := s.Joining.Preview(r.Context(), currentUser(r), chi.URLParam(r, "code"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]any{"house": card(c), "state": state})
}

func (s *Server) handleRequestJoin(w http.ResponseWriter, r *http.Request) {
	c, state, err := s.Joining.RequestJoin(r.Context(), currentUser(r), chi.URLParam(r, "code"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, map[string]any{"house": card(c), "state": state})
}

func (s *Server) handleWithdrawRequest(w http.ResponseWriter, r *http.Request) {
	s.noContent(w, r, s.Joining.WithdrawRequest(r.Context(), currentUser(r), chi.URLParam(r, "houseId")))
}

// noContent answers 204, or the error.
func (s *Server) noContent(w http.ResponseWriter, r *http.Request, err error) {
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}
