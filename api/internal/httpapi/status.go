package httpapi

import (
	"encoding/json"
	"io"
	"net/http"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/nelsul/easylife/api/internal/domain"
	"github.com/nelsul/easylife/api/internal/usecase"
)

type audienceJSON struct {
	Mode   string   `json:"mode"`
	People []string `json:"people"`
}

func (a audienceJSON) domain() domain.Audience {
	return domain.Audience{Mode: domain.AudienceMode(a.Mode), People: a.People}
}

type recipeLinkJSON struct {
	ID    string `json:"id"`
	Title string `json:"title"`
}

type statusPostJSON struct {
	ID        string          `json:"id"`
	Author    personJSON      `json:"author"`
	Caption   string          `json:"caption"`
	Recipe    *recipeLinkJSON `json:"recipe"`
	CreatedAt time.Time       `json:"created_at"`
	ExpiresAt time.Time       `json:"expires_at"`
	Seen      bool            `json:"seen"`
	Reaction  string          `json:"reaction"`
	ViewCount *int            `json:"view_count,omitempty"`
}

func statusPost(it usecase.StatusItem, mine bool) statusPostJSON {
	p := it.Post
	out := statusPostJSON{ID: p.ID, Author: person(p.Author), Caption: p.Caption, CreatedAt: p.CreatedAt, ExpiresAt: p.ExpiresAt,
		Seen: p.Seen, Reaction: p.Reaction}
	if it.Recipe != nil {
		out.Recipe = &recipeLinkJSON{it.Recipe.ID, it.Recipe.Title}
	}
	if mine {
		out.ViewCount = &p.ViewCount
	}
	return out
}

// GET /status: my live posts, and my friends' grouped by person (unseen first, then newest).
func (s *Server) handleStatusFeed(w http.ResponseWriter, r *http.Request) {
	mine, shared, err := s.Status.Feed(r.Context(), currentUser(r))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type friendJSON struct {
		Person personJSON       `json:"person"`
		Posts  []statusPostJSON `json:"posts"`
		Unseen int              `json:"unseen"`
		Latest time.Time        `json:"latest"`
	}
	out := struct {
		Mine    []statusPostJSON `json:"mine"`
		Friends []*friendJSON    `json:"friends"`
	}{Mine: []statusPostJSON{}, Friends: []*friendJSON{}}
	for _, it := range mine {
		out.Mine = append(out.Mine, statusPost(it, true))
	}
	byAuthor := map[string]*friendJSON{}
	for _, it := range shared {
		f := byAuthor[it.Post.Author.ID]
		if f == nil {
			f = &friendJSON{Person: person(it.Post.Author)}
			byAuthor[it.Post.Author.ID] = f
			out.Friends = append(out.Friends, f)
		}
		f.Posts = append(f.Posts, statusPost(it, false))
		if !it.Post.Seen {
			f.Unseen++
		}
		f.Latest = it.Post.CreatedAt
	}
	// Who still has something new comes first; then the newest.
	for i := 1; i < len(out.Friends); i++ {
		for j := i; j > 0; j-- {
			a, b := out.Friends[j-1], out.Friends[j]
			if (a.Unseen == 0 && b.Unseen > 0) || ((a.Unseen > 0) == (b.Unseen > 0) && b.Latest.After(a.Latest)) {
				out.Friends[j-1], out.Friends[j] = b, a
			}
		}
	}
	writeJSON(w, 200, out)
}

// POST /status, multipart: "photo" (a JPEG), and optional "caption", "recipe_id" and
// "audience" (JSON, for this post only).
func (s *Server) handlePostStatus(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, domain.StatusPhotoMax+64<<10)
	if err := r.ParseMultipartForm(1 << 20); err != nil {
		s.writeError(w, r, domain.ErrBadReceiptPhoto)
		return
	}
	defer func() { _ = r.MultipartForm.RemoveAll() }()
	file, _, err := r.FormFile("photo")
	if err != nil {
		s.writeError(w, r, domain.ErrBadReceiptPhoto)
		return
	}
	defer file.Close()
	photo, err := io.ReadAll(io.LimitReader(file, domain.StatusPhotoMax+1))
	if err != nil {
		s.writeError(w, r, domain.ErrBadReceiptPhoto)
		return
	}
	var audience *domain.Audience
	if raw := r.FormValue("audience"); raw != "" {
		var a audienceJSON
		if err := json.Unmarshal([]byte(raw), &a); err != nil {
			s.writeError(w, r, domain.ErrBadAudience)
			return
		}
		da := a.domain()
		audience = &da
	}
	it, err := s.Status.Post(r.Context(), currentUser(r), photo, r.FormValue("caption"), r.FormValue("recipe_id"), audience)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, statusPost(it, true))
}

func (s *Server) handleGetAudience(w http.ResponseWriter, r *http.Request) {
	a, friends, err := s.Status.Audience(r.Context(), currentUser(r))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type friendJSON struct {
		AccountID string `json:"account_id"`
		Name      string `json:"name"`
		Handle    string `json:"handle"`
		AvatarURL string `json:"avatar_url"`
	}
	out := struct {
		audienceJSON
		Friends []friendJSON `json:"friends"`
	}{audienceJSON: audienceJSON{Mode: string(a.Mode), People: a.People}, Friends: []friendJSON{}}
	if out.People == nil {
		out.People = []string{}
	}
	for _, f := range friends {
		out.Friends = append(out.Friends, friendJSON{f.ID, f.Name, f.Handle, f.AvatarURL})
	}
	writeJSON(w, 200, out)
}

func (s *Server) handleSetAudience(w http.ResponseWriter, r *http.Request) {
	var in audienceJSON
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	if err := s.Status.SetAudience(r.Context(), currentUser(r), in.domain()); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}

func (s *Server) handleStatusPhoto(w http.ResponseWriter, r *http.Request) {
	u, err := s.Status.PhotoURL(r.Context(), currentUser(r), chi.URLParam(r, "id"), r.URL.Query().Get("size") == "thumb")
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	w.Header().Set("Cache-Control", "private, max-age=600")
	http.Redirect(w, r, u, http.StatusFound)
}

func (s *Server) handleStatusSeen(w http.ResponseWriter, r *http.Request) {
	if err := s.Status.Seen(r.Context(), currentUser(r), chi.URLParam(r, "id")); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}

func (s *Server) handleStatusReaction(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Emoji string `json:"emoji"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	if err := s.Status.React(r.Context(), currentUser(r), chi.URLParam(r, "id"), in.Emoji); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}

type replyJSON struct {
	ID     string     `json:"id"`
	Person personJSON `json:"person"`
	Text   string     `json:"text"`
	At     time.Time  `json:"at"`
}

func (s *Server) handleStatusReply(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Text string `json:"text"`
	}
	if err := readJSON(r, &in); err != nil {
		s.writeError(w, r, err)
		return
	}
	reply, err := s.Status.Reply(r.Context(), currentUser(r), chi.URLParam(r, "id"), in.Text)
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	writeJSON(w, 201, replyJSON{reply.ID, person(reply.User), reply.Text, reply.At})
}

func (s *Server) handleStatusActivity(w http.ResponseWriter, r *http.Request) {
	views, replies, err := s.Status.Activity(r.Context(), currentUser(r), chi.URLParam(r, "id"))
	if err != nil {
		s.writeError(w, r, err)
		return
	}
	type viewJSON struct {
		Person   personJSON `json:"person"`
		At       time.Time  `json:"at"`
		Reaction string     `json:"reaction"`
	}
	out := struct {
		Views   []viewJSON  `json:"views"`
		Replies []replyJSON `json:"replies"`
	}{Views: []viewJSON{}, Replies: []replyJSON{}}
	for _, v := range views {
		out.Views = append(out.Views, viewJSON{person(v.User), v.At, v.Reaction})
	}
	for _, rp := range replies {
		out.Replies = append(out.Replies, replyJSON{rp.ID, person(rp.User), rp.Text, rp.At})
	}
	writeJSON(w, 200, out)
}

func (s *Server) handleDeleteStatus(w http.ResponseWriter, r *http.Request) {
	if err := s.Status.Delete(r.Context(), currentUser(r), chi.URLParam(r, "id")); err != nil {
		s.writeError(w, r, err)
		return
	}
	w.WriteHeader(204)
}
