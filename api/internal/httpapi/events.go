package httpapi

import (
	"fmt"
	"net/http"
	"sync"
	"time"

	"github.com/go-chi/chi/v5"
)

// Hub is the usecase.Events for one API process: it passes each change to the apps that have
// the house open, over Server-Sent Events (GET /api/houses/{id}/events). The app reloads the
// part that changed. One process runs in production, so an in-memory hub is enough.
type Hub struct {
	mu   sync.Mutex
	subs map[string]map[chan string]struct{} // house → subscribers
}

func NewHub() *Hub { return &Hub{subs: map[string]map[chan string]struct{}{}} }

func (h *Hub) Publish(houseID, topic string) {
	h.mu.Lock()
	defer h.mu.Unlock()
	for ch := range h.subs[houseID] {
		select {
		case ch <- topic:
		default: // a slow app catches up on its next reload
		}
	}
}

func (h *Hub) subscribe(houseID string) (chan string, func()) {
	ch := make(chan string, 16)
	h.mu.Lock()
	if h.subs[houseID] == nil {
		h.subs[houseID] = map[chan string]struct{}{}
	}
	h.subs[houseID][ch] = struct{}{}
	h.mu.Unlock()
	return ch, func() {
		h.mu.Lock()
		delete(h.subs[houseID], ch)
		if len(h.subs[houseID]) == 0 {
			delete(h.subs, houseID)
		}
		h.mu.Unlock()
	}
}

// heartbeat keeps the connection open through nginx (proxy_read_timeout 60s) and tells the app
// it is still live.
const heartbeat = 25 * time.Second

func (s *Server) handleEvents(w http.ResponseWriter, r *http.Request) {
	houseID := chi.URLParam(r, "id")
	if _, err := s.Houses.Get(r.Context(), currentUser(r).ID, houseID); err != nil {
		s.writeError(w, r, err)
		return
	}
	flusher, ok := w.(http.Flusher)
	if !ok {
		s.writeError(w, r, fmt.Errorf("events: response can't flush"))
		return
	}
	ch, stop := s.Hub.subscribe(houseID)
	defer stop()

	w.Header().Set("Content-Type", "text/event-stream")
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("X-Accel-Buffering", "no") // nginx: pass events through at once
	w.WriteHeader(http.StatusOK)
	fmt.Fprint(w, ": connected\n\n")
	flusher.Flush()

	tick := time.NewTicker(heartbeat)
	defer tick.Stop()
	for {
		select {
		case <-r.Context().Done():
			return
		case topic := <-ch:
			fmt.Fprintf(w, "event: %s\ndata: {}\n\n", topic)
		case <-tick.C:
			fmt.Fprint(w, ": ping\n\n")
		}
		flusher.Flush()
	}
}
