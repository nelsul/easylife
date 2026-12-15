# EasyLife API

The contract between the API and the apps. Base URL: `https://easylife.nelsul.com/api` in production, `http://localhost:8102/api` locally.

Apps on people's phones run older versions: **add fields, never rename or remove them.** Update this file with every endpoint change.

## Conventions

- **Login** happens at the account service (accounts.nelsul.com). The app sends its session on every call as `Authorization: Bearer <session_token>`. Without a valid one, the answer is `401`.
- **Language:** messages people read follow `Accept-Language`: English when it prefers `en`, Portuguese (pt-BR) otherwise.
- **Errors** are JSON: `{"error": "<message to show>", "code": "<stable code>"}`. Apps show `error` and branch on `code`.

| Code | Status | When |
|---|---|---|
| `unauthenticated` | 401 | No session, or an expired one |
| `accounts_unavailable` | 503 | The account service couldn't be reached; try again |
| `not_found` | 404 | It doesn't exist, **or the person isn't in that house** (both answer the same) |
| `owner_only` | 403 | Only the house's owner may do this |
| `owner_cannot_leave` | 409 | The owner tried to leave their own house |
| `house_name` | 400 | A house name must have 1 to 60 characters |
| `bad_request` | 400 | The body isn't valid JSON |
| `server` | 500 | Something failed on the server |

- Times are RFC 3339. Ids are UUIDs.

## Shapes

**Person**: `{"id", "name", "handle", "avatar_url"}`. `id` is EasyLife's id for the person (not the account service's).

**House**: `{"id", "name", "role", "member_count", "created_at"}`. `role` is the caller's: `owner` or `member`.

**Member**: a Person plus `{"role", "joined_at"}`.

## Endpoints

### `GET /health`
No login. `{"ok": true}`.

### `POST /session/forget`
Call it on logout, with the session being dropped. The API stops trusting it at once instead of within a minute. `204`.

### `GET /me`
The caller, as a Person.

### `GET /houses`
`{"houses": [House]}`: every house the caller is in, oldest first.

### `POST /houses`
Body `{"name"}`. Creates a house with the caller as its owner. `201` with the House.

### `GET /houses/{id}`
The House.

### `PATCH /houses/{id}`
Body `{"name"}`. Owner only. `200` with the House.

### `DELETE /houses/{id}`
Owner only. Deletes the house and everything in it. `204`.

### `GET /houses/{id}/members`
`{"members": [Member]}`, the owner first.

### `DELETE /houses/{id}/members/{userId}`
With the caller's own id: leave the house (members only; the owner gets `owner_cannot_leave`). With someone else's id: remove them (owner only). `204`.
