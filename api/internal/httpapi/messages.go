package httpapi

import (
	"errors"
	"net/http"
	"strings"

	"github.com/nelsul/easylife/api/internal/domain"
)

// The messages people read, in Portuguese (the default) and English, chosen by Accept-Language.
type message struct {
	status int
	pt, en string
}

var messages = map[string]message{
	domain.ErrUnauthenticated.Code:     {401, "Entre para continuar.", "Sign in to continue."},
	domain.ErrAccountsUnavailable.Code: {503, "Não deu para conferir o seu login agora. Tente de novo.", "We couldn't check your sign-in right now. Try again."},
	domain.ErrNotFound.Code:            {404, "Não encontrado.", "Not found."},
	domain.ErrOwnerOnly.Code:           {403, "Só o dono da casa pode fazer isso.", "Only the house's owner can do that."},
	domain.ErrOwnerCannotLeave.Code:    {409, "O dono não pode sair da própria casa. Para encerrá-la, apague a casa.", "The owner can't leave their own house. To close it, delete the house."},
	domain.ErrHouseName.Code:           {400, "Dê um nome à casa, com até 60 letras.", "Give the house a name of up to 60 characters."},
	domain.ErrNotFriends.Code:          {403, "Você só pode convidar amigos.", "You can only invite friends."},
	domain.ErrAlreadyMember.Code:       {409, "Essa pessoa já está na casa.", "They're already in this house."},
	domain.ErrLinkExpired.Code:         {410, "Esse link não vale mais. Peça um novo ao dono da casa.", "This link no longer works. Ask the house's owner for a new one."},
	"bad_request":                      {400, "Pedido inválido.", "Invalid request."},
	"server":                           {500, "Algo deu errado do nosso lado. Tente de novo.", "Something went wrong on our side. Try again."},
}

// english tells whether the request prefers English over Portuguese.
func english(r *http.Request) bool {
	for _, part := range strings.Split(r.Header.Get("Accept-Language"), ",") {
		tag := strings.ToLower(strings.TrimSpace(strings.SplitN(part, ";", 2)[0]))
		switch {
		case strings.HasPrefix(tag, "pt"):
			return false
		case strings.HasPrefix(tag, "en"):
			return true
		}
	}
	return false
}

// writeError answers with the message for code, or for err when it is a domain.Error.
func (s *Server) writeError(w http.ResponseWriter, r *http.Request, err error) {
	code := "server"
	var de *domain.Error
	if errors.As(err, &de) {
		code = de.Code
	}
	m, ok := messages[code]
	if !ok {
		code, m = "server", messages["server"]
	}
	if m.status >= 500 {
		s.Log.Error("request failed", "method", r.Method, "path", r.URL.Path, "err", err)
	}
	text := m.pt
	if english(r) {
		text = m.en
	}
	writeJSON(w, m.status, map[string]string{"error": text, "code": code})
}
