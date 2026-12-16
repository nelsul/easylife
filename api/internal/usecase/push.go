package usecase

import (
	"context"
	"encoding/hex"
	"errors"
	"log/slog"
	"sort"
	"strings"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// DeviceRepository keeps the phones that get each person's pushes.
type DeviceRepository interface {
	// SaveDevice records the phone; a token belongs to one person, so signing in as someone
	// else on the phone moves it.
	SaveDevice(ctx context.Context, d domain.Device) error
	DeleteDevice(ctx context.Context, userID, token string) error
	// ForgetDevice drops a token APNs no longer takes.
	ForgetDevice(ctx context.Context, token string) error
	Devices(ctx context.Context, userIDs []string) ([]domain.Device, error)
}

// PushSender delivers one notice to one phone (APNs today). It answers domain.ErrDeviceGone
// for a phone that no longer takes them.
type PushSender interface {
	Send(ctx context.Context, d domain.Device, n domain.Notice) error
}

// Notifier tells people about something without making the request wait. A nil Notifier, or a
// nil *Push, tells nobody.
type Notifier interface {
	Notify(userIDs []string, n domain.Notice)
}

type pushJob struct {
	users  []string
	notice domain.Notice
}

// Push sends notices to people's phones in the background; without a Sender it only keeps the
// devices.
type Push struct {
	Devices DeviceRepository
	Sender  PushSender
	Log     *slog.Logger
	queue   chan pushJob
}

// NewPush makes the queue; Run sends what it gets.
func NewPush(devices DeviceRepository, sender PushSender, log *slog.Logger) *Push {
	return &Push{Devices: devices, Sender: sender, Log: log, queue: make(chan pushJob, 256)}
}

// Register makes the phone get the person's pushes.
func (p *Push) Register(ctx context.Context, userID, token string, sandbox bool) error {
	token = strings.ToLower(strings.TrimSpace(token))
	if len(token) < 32 || len(token) > domain.DeviceTokenMax {
		return domain.ErrBadDevice
	}
	if _, err := hex.DecodeString(token); err != nil {
		return domain.ErrBadDevice
	}
	return p.Devices.SaveDevice(ctx, domain.Device{UserID: userID, Token: token, Sandbox: sandbox})
}

// Unregister stops the phone getting the person's pushes (on sign-out).
func (p *Push) Unregister(ctx context.Context, userID, token string) error {
	return p.Devices.DeleteDevice(ctx, userID, strings.ToLower(token))
}

// Notify queues the notice for the people's phones. A full queue drops it: a push is a nudge,
// and the app shows the same things when opened.
func (p *Push) Notify(userIDs []string, n domain.Notice) {
	if p == nil || p.Sender == nil || len(userIDs) == 0 {
		return
	}
	select {
	case p.queue <- pushJob{userIDs, n}:
	default:
		p.Log.Warn("push queue full: notice dropped", "kind", n.Kind)
	}
}

// Run sends queued notices until ctx ends.
func (p *Push) Run(ctx context.Context) {
	for {
		select {
		case <-ctx.Done():
			return
		case j := <-p.queue:
			send, cancel := context.WithTimeout(ctx, 30*time.Second)
			p.Deliver(send, j.users, j.notice)
			cancel()
		}
	}
}

// Deliver sends the notice to every phone of the people now, and forgets the phones APNs no
// longer takes.
func (p *Push) Deliver(ctx context.Context, userIDs []string, n domain.Notice) {
	devices, err := p.Devices.Devices(ctx, userIDs)
	if err != nil {
		p.Log.Warn("push: devices", "err", err)
		return
	}
	for _, d := range devices {
		err := p.Sender.Send(ctx, d, n)
		if errors.Is(err, domain.ErrDeviceGone) {
			if err := p.Devices.ForgetDevice(ctx, d.Token); err != nil {
				p.Log.Warn("push: forget device", "err", err)
			}
		} else if err != nil {
			p.Log.Warn("push: send", "kind", n.Kind, "err", err)
		}
	}
}

func notify(n Notifier, userIDs []string, notice domain.Notice) {
	if n != nil {
		n.Notify(userIDs, notice)
	}
}

// NotifyExpiring tells everyone in each house about the items that started expiring since the
// last time (each item once, and again if its date changes): one notice per house.
func (s *Stock) NotifyExpiring(ctx context.Context, today time.Time) error {
	items, err := s.Repo.ClaimExpiring(ctx, today)
	if err != nil || len(items) == 0 {
		return err
	}
	byHouse := map[string][]domain.ExpiringItem{}
	var order []string
	for _, it := range items {
		if _, ok := byHouse[it.HouseID]; !ok {
			order = append(order, it.HouseID)
		}
		byHouse[it.HouseID] = append(byHouse[it.HouseID], it)
	}
	sort.Strings(order)
	for _, houseID := range order {
		list := byHouse[houseID]
		members, err := s.Houses.Members(ctx, houseID)
		if err != nil {
			return err
		}
		users := make([]string, 0, len(members))
		for _, m := range members {
			users = append(users, m.User.ID)
		}
		names := make([]string, 0, len(list))
		for _, it := range list {
			names = append(names, it.Name)
		}
		notify(s.Notify, users, domain.Notice{Kind: domain.NoticeExpiring, HouseID: houseID, House: list[0].House, Items: names})
	}
	return nil
}
