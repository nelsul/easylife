package httpapi

import (
	"net/http"

	"github.com/go-chi/chi/v5"
)

func (s *Server) handleForgetSession(w http.ResponseWriter, r *http.Request) {
	s.Sessions.Forget(bearer(r))
	w.WriteHeader(http.StatusNoContent)
}

func (s *Server) handleMe(w http.ResponseWriter, r *http.Request) {
	me := struct {
		personJSON
		RecipeAdmin bool `json:"recipe_admin"`
	}{personJSON: person(currentUser(r))}
	if s.Recipes != nil {
		admin, err := s.Recipes.IsAdmin(r.Context(), currentUser(r))
		if err != nil {
			s.writeError(w, r, err)
			return
		}
		me.RecipeAdmin = admin
	}
	writeJSON(w, 200, me)
}

func (s *Server) handleListHouses(w http.ResponseWriter, r *http.Request) {
	list, err := s.Houses.List(r.Context(), currentUser(r).ID)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]houseJSON, 0, len(list))
	for _, h := range list {
		out = append(out, house(h))
	}
	writeJSON(w, 200, map[string]any{"houses": out})
}

type houseInput struct {
	Name string `json:"name"`
}

func (s *Server) handleCreateHouse(w http.ResponseWriter, r *http.Request) {
	var in houseInput
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	h, err := s.Houses.Create(r.Context(), currentUser(r).ID, in.Name)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, house(h))
}

func (s *Server) handleGetHouse(w http.ResponseWriter, r *http.Request) {
	h, err := s.Houses.Get(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, house(h))
}

// handleUpdateHouse changes the fields sent: the name, the warning before expiry, or both.
func (s *Server) handleUpdateHouse(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Name         *string `json:"name"`
		ExpiringDays *int    `json:"expiring_days"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	if in.Name == nil && in.ExpiringDays == nil {
		s.writeError(w, r, errBadRequest)
		return
	}
	user, id := currentUser(r).ID, chi.URLParam(r, "id")
	h, err := s.Houses.Get(r.Context(), user, id)
	if err == nil && in.Name != nil {
		h, err = s.Houses.Rename(r.Context(), user, id, *in.Name)
	}
	if err == nil && in.ExpiringDays != nil {
		h, err = s.Houses.SetExpiringDays(r.Context(), user, id, *in.ExpiringDays)
	}
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 200, house(h))
}

func (s *Server) handleDeleteHouse(w http.ResponseWriter, r *http.Request) {
	if err := s.Houses.Delete(r.Context(), currentUser(r).ID, chi.URLParam(r, "id")); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

func (s *Server) handleListMembers(w http.ResponseWriter, r *http.Request) {
	list, err := s.Houses.Members(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	out := make([]memberJSON, 0, len(list))
	for _, m := range list {
		out = append(out, memberJSON{personJSON: person(m.User), Role: string(m.Role), JoinedAt: m.JoinedAt})
	}
	writeJSON(w, 200, map[string]any{"members": out})
}

func (s *Server) handleRemoveMember(w http.ResponseWriter, r *http.Request) {
	err := s.Houses.RemoveMember(r.Context(), currentUser(r).ID, chi.URLParam(r, "id"), chi.URLParam(r, "userId"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}
