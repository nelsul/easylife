package domain

import "errors"

// Device is a phone that gets a person's push notifications.
type Device struct {
	UserID string
	// Token is the APNs device token, in hex.
	Token string
	// Sandbox: a build signed for development, whose tokens belong to APNs's sandbox.
	Sandbox bool
}

// DeviceTokenMax is the longest device token taken, in characters.
const DeviceTokenMax = 200

var (
	// ErrBadDevice: a device token must be hex, 32 to DeviceTokenMax characters.
	ErrBadDevice = &Error{"bad_device"}
	// ErrDeviceGone: the phone no longer takes pushes for the app (uninstalled, or a new token).
	ErrDeviceGone = errors.New("device gone")
)

// NoticeKind is what a push notification is about.
type NoticeKind string

const (
	// NoticeInvited goes to someone the owner invited: "Ana invited you to Home".
	NoticeInvited NoticeKind = "invited"
	// NoticeJoinRequest goes to the owner when someone asks to join through the link.
	NoticeJoinRequest NoticeKind = "join_request"
	// NoticeJoinApproved goes to someone the owner let in.
	NoticeJoinApproved NoticeKind = "join_approved"
	// NoticeExpiring goes to everyone in a house, once a day, for items that started expiring.
	NoticeExpiring NoticeKind = "expiring"
)

// Notice is one push notification, before it is put into words: the app has the words, in the
// person's language.
type Notice struct {
	Kind    NoticeKind
	HouseID string
	House   string
	// Actor is the name of the person who did it (invites and requests).
	Actor string
	// Items are the names of the expiring items, soonest first.
	Items []string
}

// ExpiringItem is a stock item that started expiring, for the daily notice.
type ExpiringItem struct {
	HouseID, House, Name string
}
