package postgres

import (
	"context"
	"encoding/json"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/nelsul/easylife/api/internal/domain"
)

// Recipes is the usecase.RecipeRepository on Postgres.
type Recipes struct{ DB *pgxpool.Pool }

type ingredientJSON struct {
	Name     string `json:"name"`
	Amount   string `json:"amount"`
	Optional bool   `json:"optional,omitempty"`
}

func ingredientsJSON(list []domain.Ingredient) []byte {
	out := make([]ingredientJSON, len(list))
	for i, in := range list {
		out[i] = ingredientJSON(in)
	}
	b, _ := json.Marshal(out)
	return b
}

const recipeColumns = `r.id, r.title, r.summary, r.servings, r.minutes, r.ingredients, r.steps, r.photos::text[], r.status,
	r.by_ai, r.decline_note, r.created_at, r.updated_at, u.id, u.account_id, u.name, u.handle, u.avatar_url`

func scanRecipe(row pgx.Row) (domain.Recipe, error) {
	var r domain.Recipe
	var ingredients []byte
	var status string
	err := row.Scan(&r.ID, &r.Title, &r.Summary, &r.Servings, &r.Minutes, &ingredients, &r.Steps, &r.Photos, &status,
		&r.ByAI, &r.DeclineNote, &r.CreatedAt, &r.UpdatedAt, &r.Author.ID, &r.Author.AccountID, &r.Author.Name, &r.Author.Handle, &r.Author.AvatarURL)
	if err != nil {
		return r, err
	}
	r.Status = domain.RecipeStatus(status)
	var list []ingredientJSON
	if err := json.Unmarshal(ingredients, &list); err != nil {
		return r, err
	}
	for _, in := range list {
		r.Ingredients = append(r.Ingredients, domain.Ingredient(in))
	}
	return r, nil
}

func (p *Recipes) list(ctx context.Context, sql string, args ...any) ([]domain.Recipe, error) {
	rows, err := p.DB.Query(ctx, sql, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.Recipe
	for rows.Next() {
		r, err := scanRecipe(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, r)
	}
	return out, rows.Err()
}

func (p *Recipes) CreateRecipe(ctx context.Context, authorID string, f domain.RecipeFields, byAI bool) (string, error) {
	var id string
	err := p.DB.QueryRow(ctx, `INSERT INTO recipes (author_id, title, summary, servings, minutes, ingredients, steps, by_ai)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8) RETURNING id`,
		authorID, f.Title, f.Summary, f.Servings, f.Minutes, ingredientsJSON(f.Ingredients), f.Steps, byAI).Scan(&id)
	return id, err
}

func (p *Recipes) UpdateRecipe(ctx context.Context, id string, f domain.RecipeFields) error {
	tag, err := p.DB.Exec(ctx, `UPDATE recipes SET title = $2, summary = $3, servings = $4, minutes = $5, ingredients = $6,
		steps = $7, status = 'pending', decline_note = '', updated_at = now() WHERE id = $1`,
		id, f.Title, f.Summary, f.Servings, f.Minutes, ingredientsJSON(f.Ingredients), f.Steps)
	return one(err, tag.RowsAffected())
}

func (p *Recipes) DeleteRecipe(ctx context.Context, id string) ([]string, error) {
	var photos []string
	err := p.DB.QueryRow(ctx, `DELETE FROM recipes WHERE id = $1 RETURNING photos::text[]`, id).Scan(&photos)
	return photos, notFound(err)
}

func (p *Recipes) Recipe(ctx context.Context, id string) (domain.Recipe, error) {
	r, err := scanRecipe(p.DB.QueryRow(ctx, `SELECT `+recipeColumns+` FROM recipes r JOIN users u ON u.id = r.author_id WHERE r.id = $1`, id))
	return r, notFound(err)
}

func (p *Recipes) Visible(ctx context.Context, viewerID, query string, limit int) ([]domain.Recipe, error) {
	return p.list(ctx, `SELECT `+recipeColumns+` FROM recipes r JOIN users u ON u.id = r.author_id
		WHERE (r.status = 'approved' OR r.author_id = $1 OR EXISTS (
			SELECT 1 FROM house_members a JOIN house_members b ON b.house_id = a.house_id
			WHERE a.user_id = $1 AND b.user_id = r.author_id))
		AND ($2 = '' OR strpos(lower(r.title), lower($2)) > 0)
		ORDER BY r.updated_at DESC LIMIT $3`, viewerID, query, limit)
}

func (p *Recipes) SharesHouse(ctx context.Context, a, b string) (bool, error) {
	var ok bool
	err := p.DB.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM house_members x JOIN house_members y ON y.house_id = x.house_id
		WHERE x.user_id = $1 AND y.user_id = $2)`, a, b).Scan(&ok)
	return ok, err
}

func (p *Recipes) Pending(ctx context.Context) ([]domain.Recipe, error) {
	return p.list(ctx, `SELECT `+recipeColumns+` FROM recipes r JOIN users u ON u.id = r.author_id
		WHERE r.status = 'pending' ORDER BY r.updated_at LIMIT 500`)
}

func (p *Recipes) SetStatus(ctx context.Context, id string, status domain.RecipeStatus, reviewerID, note string) error {
	tag, err := p.DB.Exec(ctx, `UPDATE recipes SET status = $2, decline_note = $3, reviewed_by = $4, reviewed_at = now()
		WHERE id = $1`, id, string(status), note, reviewerID)
	return one(err, tag.RowsAffected())
}

func (p *Recipes) AddRecipePhoto(ctx context.Context, recipeID, photoID string) error {
	tag, err := p.DB.Exec(ctx, `UPDATE recipes SET photos = photos || $2::uuid, updated_at = now(),
			status = CASE WHEN status = 'approved' THEN 'pending' ELSE status END
		WHERE id = $1 AND cardinality(photos) < $3`, recipeID, photoID, domain.RecipePhotosMax)
	if err == nil && tag.RowsAffected() == 0 {
		return domain.ErrRecipePhotos
	}
	return notFound(err)
}

func (p *Recipes) DeleteRecipePhoto(ctx context.Context, recipeID, photoID string) error {
	tag, err := p.DB.Exec(ctx, `UPDATE recipes SET photos = array_remove(photos, $2::uuid), updated_at = now()
		WHERE id = $1 AND $2::uuid = ANY (photos)`, recipeID, photoID)
	return one(err, tag.RowsAffected())
}

func (p *Recipes) users(ctx context.Context, sql string, args ...any) ([]domain.User, error) {
	rows, err := p.DB.Query(ctx, sql, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []domain.User
	for rows.Next() {
		var u domain.User
		if err := rows.Scan(&u.ID, &u.AccountID, &u.Name, &u.Handle, &u.AvatarURL); err != nil {
			return nil, err
		}
		out = append(out, u)
	}
	return out, rows.Err()
}

func (p *Recipes) Admins(ctx context.Context) ([]domain.User, error) {
	return p.users(ctx, `SELECT u.id, u.account_id, u.name, u.handle, u.avatar_url FROM recipe_admins a
		JOIN users u ON u.id = a.user_id ORDER BY a.created_at`)
}

func (p *Recipes) IsAdmin(ctx context.Context, userID string) (bool, error) {
	var ok bool
	err := p.DB.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM recipe_admins WHERE user_id = $1)`, userID).Scan(&ok)
	return ok, err
}

func (p *Recipes) AddAdmin(ctx context.Context, userID, by string) error {
	_, err := p.DB.Exec(ctx, `INSERT INTO recipe_admins (user_id, added_by) VALUES ($1, $2) ON CONFLICT DO NOTHING`, userID, by)
	return err
}

func (p *Recipes) RemoveAdmin(ctx context.Context, userID string) error {
	tag, err := p.DB.Exec(ctx, `DELETE FROM recipe_admins WHERE user_id = $1`, userID)
	return one(err, tag.RowsAffected())
}

func (p *Recipes) UserByHandle(ctx context.Context, handle string) (domain.User, error) {
	list, err := p.users(ctx, `SELECT id, account_id, name, handle, avatar_url FROM users WHERE lower(handle) = lower($1) LIMIT 1`, handle)
	if err == nil && len(list) == 0 {
		err = domain.ErrNotFound
	}
	if len(list) == 0 {
		return domain.User{}, err
	}
	return list[0], err
}
