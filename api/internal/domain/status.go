package domain

import (
	"strings"
	"time"
	"unicode/utf8"
)

// StatusTTL is how long a food status lives; then it is deleted for good.
const StatusTTL = 24 * time.Hour

const (
	CaptionMax     = 150
	ReplyMax       = 300
	StatusPhotoMax = ReceiptPhotoMax
)

// AudienceMode is who sees a person's status: all their friends, all but some, or only some.
type AudienceMode string

const (
	AudienceAll    AudienceMode = "all"
	AudienceExcept AudienceMode = "except"
	AudienceOnly   AudienceMode = "only"
)

// Audience is a choice of friends, by account id. New friends are in for "all" and "except".
type Audience struct {
	Mode   AudienceMode
	People []string
}

// Pick applies the choice to the person's friends (account ids).
func (a Audience) Pick(friends []string) []string {
	listed := map[string]bool{}
	for _, p := range a.People {
		listed[p] = true
	}
	var out []string
	for _, f := range friends {
		switch a.Mode {
		case AudienceExcept:
			if !listed[f] {
				out = append(out, f)
			}
		case AudienceOnly:
			if listed[f] {
				out = append(out, f)
			}
		default:
			out = append(out, f)
		}
	}
	return out
}

// Valid tells whether the mode is known.
func (a Audience) Valid() bool {
	return a.Mode == AudienceAll || a.Mode == AudienceExcept || a.Mode == AudienceOnly
}

// Reactions are the emoji a friend can react with.
var Reactions = []string{"😋", "❤️", "🔥", "👏", "😂", "😮"}

// IsReaction tells whether e is one of Reactions.
func IsReaction(e string) bool {
	for _, r := range Reactions {
		if r == e {
			return true
		}
	}
	return false
}

// StatusPost is a photo of food, seen by some friends for StatusTTL.
type StatusPost struct {
	ID        string
	Author    User
	Caption   string
	RecipeID  string
	CreatedAt time.Time
	ExpiresAt time.Time
	// Seen: the person asking has viewed it. Their own reaction, if any.
	Seen     bool
	Reaction string
	// ViewCount is how many friends viewed it; filled for the author's own posts.
	ViewCount int
}

// StatusView is someone who viewed a post, with their reaction (if any).
type StatusView struct {
	User     User
	At       time.Time
	Reaction string
}

// StatusReply is a friend's text answer to a post; only the author sees it.
type StatusReply struct {
	ID   string
	User User
	Text string
	At   time.Time
}

var (
	// ErrCaption: a caption has at most CaptionMax characters.
	ErrCaption = &Error{"caption"}
	// ErrBadAudience: the audience's mode is all, except or only.
	ErrBadAudience = &Error{"bad_audience"}
	// ErrNoAudience: the post would be seen by nobody.
	ErrNoAudience = &Error{"no_audience"}
	// ErrBadReaction: not one of the reactions offered.
	ErrBadReaction = &Error{"bad_reaction"}
	// ErrReply: a reply has 1 to ReplyMax characters.
	ErrReply = &Error{"reply"}
	// ErrOwnStatus: people don't view, react to or reply to their own posts.
	ErrOwnStatus = &Error{"own_status"}
)

// CleanCaption trims a caption and checks its length.
func CleanCaption(c string) (string, error) {
	c = strings.TrimSpace(c)
	if utf8.RuneCountInString(c) > CaptionMax {
		return "", ErrCaption
	}
	return c, nil
}

// CleanReply trims a reply and checks its length.
func CleanReply(t string) (string, error) {
	t = strings.TrimSpace(t)
	if t == "" || utf8.RuneCountInString(t) > ReplyMax {
		return "", ErrReply
	}
	return t, nil
}
