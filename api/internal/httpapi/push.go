package httpapi

import (
	"net/http"

	"github.com/go-chi/chi/v5"
)

// POST /me/devices {token, sandbox}: this phone gets my pushes.
func (s *Server) handleAddDevice(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Token   string `json:"token"`
		Sandbox bool   `json:"sandbox"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	if err := s.Push.Register(r.Context(), currentUser(r).ID, in.Token, in.Sandbox); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}

// DELETE /me/devices/{token}: on sign-out, this phone stops getting my pushes.
func (s *Server) handleRemoveDevice(w http.ResponseWriter, r *http.Request) {
	if err := s.Push.Unregister(r.Context(), currentUser(r).ID, chi.URLParam(r, "token")); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}
