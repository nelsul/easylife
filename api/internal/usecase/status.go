package usecase

import (
	"context"
	"fmt"
	"time"

	"github.com/nelsul/easylife/api/internal/domain"
)

// StatusRepository keeps the food status: posts with the accounts that may see them, views,
// reactions and replies, and each person's saved audience.
type StatusRepository interface {
	// Audience is the person's saved choice; found is false when they never chose.
	Audience(ctx context.Context, userID string) (a domain.Audience, found bool, err error)
	SetAudience(ctx context.Context, userID string, a domain.Audience) error
	// CreatePost saves a post (id chosen by the caller) seen by the given accounts.
	CreatePost(ctx context.Context, id, authorID, caption, recipeID string, viewers []string, createdAt time.Time) error
	Post(ctx context.Context, id string) (domain.StatusPost, error)
	// MayView tells whether the account is among the post's viewers.
	MayView(ctx context.Context, postID, accountID string) (bool, error)
	// Feed is the live posts others shared with the account, oldest first, with whether userID
	// saw each and their reaction.
	Feed(ctx context.Context, userID, accountID string, now time.Time) ([]domain.StatusPost, error)
	// Mine is the author's live posts, oldest first, with their view counts.
	Mine(ctx context.Context, authorID string, now time.Time) ([]domain.StatusPost, error)
	DeletePost(ctx context.Context, id string) error
	// View records that the person saw the post; React sets (or with "" clears) their reaction.
	View(ctx context.Context, postID, userID string) error
	React(ctx context.Context, postID, userID, emoji string) error
	Reply(ctx context.Context, postID, userID, text string) (domain.StatusReply, error)
	Views(ctx context.Context, postID string) ([]domain.StatusView, error)
	Replies(ctx context.Context, postID string) ([]domain.StatusReply, error)
	// DeleteExpired removes the posts that expired before now, with everything about them, and
	// answers their ids.
	DeleteExpired(ctx context.Context, now time.Time) ([]string, error)
}

// Status is the food status: photos friends see for domain.StatusTTL.
type Status struct {
	Repo     StatusRepository
	Accounts AccountDirectory
	Photos   PhotoStore
	Images   ImageProcessor
	// Recipes checks that a linked recipe can be seen.
	Recipes *Recipes
	// Notify tells authors about reactions and replies; nil tells nobody.
	Notify Notifier
	Now    func() time.Time
}

// StatusItem is a post with the recipe it links to, when the person asking may see it.
type StatusItem struct {
	Post   domain.StatusPost
	Recipe *domain.Recipe
}

func (st *Status) now() time.Time {
	if st.Now != nil {
		return st.Now()
	}
	return time.Now()
}

// Audience is the person's saved choice (all friends until they choose) and their friends.
func (st *Status) Audience(ctx context.Context, u domain.User) (domain.Audience, []domain.Account, error) {
	a, found, err := st.Repo.Audience(ctx, u.ID)
	if err != nil {
		return a, nil, err
	}
	if !found {
		a = domain.Audience{Mode: domain.AudienceAll}
	}
	friends, err := st.Accounts.Friends(ctx, u.AccountID)
	return a, friends, err
}

// SetAudience saves who sees the person's posts from now on.
func (st *Status) SetAudience(ctx context.Context, u domain.User, a domain.Audience) error {
	if !a.Valid() {
		return domain.ErrBadAudience
	}
	if a.Mode == domain.AudienceAll {
		a.People = nil
	}
	return st.Repo.SetAudience(ctx, u.ID, a)
}

// Post shares a photo with the person's friends (the saved audience, or this post's own) for
// domain.StatusTTL.
func (st *Status) Post(ctx context.Context, u domain.User, jpeg []byte, caption, recipeID string, audience *domain.Audience) (StatusItem, error) {
	if len(jpeg) < 3 || len(jpeg) > domain.StatusPhotoMax || jpeg[0] != 0xFF || jpeg[1] != 0xD8 || jpeg[2] != 0xFF {
		return StatusItem{}, domain.ErrBadReceiptPhoto
	}
	caption, err := domain.CleanCaption(caption)
	if err != nil {
		return StatusItem{}, err
	}
	var recipe *domain.Recipe
	if recipeID != "" {
		r, err := st.Recipes.Get(ctx, u, recipeID)
		if err != nil {
			return StatusItem{}, err
		}
		recipe = &r
	}
	saved, friends, err := st.Audience(ctx, u)
	if err != nil {
		return StatusItem{}, err
	}
	if audience == nil {
		audience = &saved
	} else if !audience.Valid() {
		return StatusItem{}, domain.ErrBadAudience
	}
	ids := make([]string, len(friends))
	for i, f := range friends {
		ids[i] = f.ID
	}
	viewers := audience.Pick(ids)
	if len(viewers) == 0 {
		return StatusItem{}, domain.ErrNoAudience
	}
	pics, err := st.Images.Fit(jpeg, PhotoSide, ThumbSide)
	if err != nil {
		return StatusItem{}, err
	}
	id := newUUID()
	for i, thumb := range []bool{false, true} {
		if err := st.Photos.Put(ctx, statusPhotoKey(id, thumb), pics[i].Data, pics[i].ContentType); err != nil {
			st.forget(ctx, id)
			return StatusItem{}, err
		}
	}
	now := st.now()
	if err := st.Repo.CreatePost(ctx, id, u.ID, caption, recipeID, viewers, now); err != nil {
		st.forget(ctx, id)
		return StatusItem{}, err
	}
	post, err := st.Repo.Post(ctx, id)
	return StatusItem{post, recipe}, err
}

// Feed is the person's own live posts and the ones friends shared with them.
func (st *Status) Feed(ctx context.Context, u domain.User) (mine, friends []StatusItem, err error) {
	now := st.now()
	own, err := st.Repo.Mine(ctx, u.ID, now)
	if err != nil {
		return nil, nil, err
	}
	shared, err := st.Repo.Feed(ctx, u.ID, u.AccountID, now)
	if err != nil {
		return nil, nil, err
	}
	if mine, err = st.items(ctx, u, own); err != nil {
		return nil, nil, err
	}
	friends, err = st.items(ctx, u, shared)
	return mine, friends, err
}

// items adds the linked recipes the person may see.
func (st *Status) items(ctx context.Context, u domain.User, posts []domain.StatusPost) ([]StatusItem, error) {
	out := make([]StatusItem, 0, len(posts))
	for _, p := range posts {
		item := StatusItem{Post: p}
		if p.RecipeID != "" {
			r, err := st.Recipes.Get(ctx, u, p.RecipeID)
			if err == nil {
				item.Recipe = &r
			} else if err != domain.ErrNotFound {
				return nil, err
			}
		}
		out = append(out, item)
	}
	return out, nil
}

// visible is a live post the person wrote or may view; anything else reads as not found.
func (st *Status) visible(ctx context.Context, u domain.User, id string) (domain.StatusPost, error) {
	p, err := st.Repo.Post(ctx, id)
	if err != nil {
		return p, err
	}
	if !p.ExpiresAt.After(st.now()) {
		return p, domain.ErrNotFound
	}
	if p.Author.ID == u.ID {
		return p, nil
	}
	ok, err := st.Repo.MayView(ctx, id, u.AccountID)
	if err == nil && !ok {
		err = domain.ErrNotFound
	}
	return p, err
}

// friendsPost is a live post someone else shared with the person.
func (st *Status) friendsPost(ctx context.Context, u domain.User, id string) (domain.StatusPost, error) {
	p, err := st.visible(ctx, u, id)
	if err == nil && p.Author.ID == u.ID {
		err = domain.ErrOwnStatus
	}
	return p, err
}

// PhotoURL is a short-lived link to the post's photo, or its thumbnail.
func (st *Status) PhotoURL(ctx context.Context, u domain.User, id string, thumb bool) (string, error) {
	if _, err := st.visible(ctx, u, id); err != nil {
		return "", err
	}
	return st.Photos.URL(ctx, statusPhotoKey(id, thumb))
}

// Seen records that the person viewed a friend's post.
func (st *Status) Seen(ctx context.Context, u domain.User, id string) error {
	if _, err := st.friendsPost(ctx, u, id); err != nil {
		return err
	}
	return st.Repo.View(ctx, id, u.ID)
}

// React sets the person's reaction to a friend's post ("" takes it back).
func (st *Status) React(ctx context.Context, u domain.User, id, emoji string) error {
	if emoji != "" && !domain.IsReaction(emoji) {
		return domain.ErrBadReaction
	}
	p, err := st.friendsPost(ctx, u, id)
	if err != nil {
		return err
	}
	if err := st.Repo.View(ctx, id, u.ID); err != nil {
		return err
	}
	if err := st.Repo.React(ctx, id, u.ID, emoji); err != nil {
		return err
	}
	if emoji != "" {
		notify(st.Notify, []string{p.Author.ID}, domain.Notice{Kind: domain.NoticeStatusReaction, PostID: id, Actor: u.Name, Emoji: emoji})
	}
	return nil
}

// Reply sends the author a text answer to their post.
func (st *Status) Reply(ctx context.Context, u domain.User, id, text string) (domain.StatusReply, error) {
	text, err := domain.CleanReply(text)
	if err != nil {
		return domain.StatusReply{}, err
	}
	p, err := st.friendsPost(ctx, u, id)
	if err != nil {
		return domain.StatusReply{}, err
	}
	if err := st.Repo.View(ctx, id, u.ID); err != nil {
		return domain.StatusReply{}, err
	}
	reply, err := st.Repo.Reply(ctx, id, u.ID, text)
	if err == nil {
		notify(st.Notify, []string{p.Author.ID}, domain.Notice{Kind: domain.NoticeStatusReply, PostID: id, Actor: u.Name, Text: text})
	}
	return reply, err
}

// Activity is who viewed the author's post (with their reactions) and the replies.
func (st *Status) Activity(ctx context.Context, u domain.User, id string) ([]domain.StatusView, []domain.StatusReply, error) {
	p, err := st.visible(ctx, u, id)
	if err != nil {
		return nil, nil, err
	}
	if p.Author.ID != u.ID {
		return nil, nil, domain.ErrAuthorOnly
	}
	views, err := st.Repo.Views(ctx, id)
	if err != nil {
		return nil, nil, err
	}
	replies, err := st.Repo.Replies(ctx, id)
	return views, replies, err
}

// Delete takes the author's post down at once.
func (st *Status) Delete(ctx context.Context, u domain.User, id string) error {
	p, err := st.visible(ctx, u, id)
	if err != nil {
		return err
	}
	if p.Author.ID != u.ID {
		return domain.ErrAuthorOnly
	}
	if err := st.Repo.DeletePost(ctx, id); err != nil {
		return err
	}
	st.forget(ctx, id)
	return nil
}

// CleanExpired deletes for good the posts older than domain.StatusTTL and their photos.
func (st *Status) CleanExpired(ctx context.Context) error {
	ids, err := st.Repo.DeleteExpired(ctx, st.now())
	for _, id := range ids {
		for _, thumb := range []bool{false, true} {
			if err := st.Photos.Delete(ctx, statusPhotoKey(id, thumb)); err != nil {
				return fmt.Errorf("delete status photo: %w", err)
			}
		}
	}
	return err
}

func statusPhotoKey(id string, thumb bool) string {
	if thumb {
		return "status/" + id + "/thumb"
	}
	return "status/" + id
}

// forget deletes a post's photo and thumbnail from storage.
func (st *Status) forget(ctx context.Context, id string) {
	_ = st.Photos.Delete(ctx, statusPhotoKey(id, false))
	_ = st.Photos.Delete(ctx, statusPhotoKey(id, true))
}
