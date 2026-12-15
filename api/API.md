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
| `not_friends` | 403 | Only friends (at the account service) can be invited |
| `already_member` | 409 | The person is already in the house |
| `link_expired` | 410 | The link is older than 7 days, or the owner made a new one |
| `bad_request` | 400 | The body isn't valid JSON |
| `server` | 500 | Something failed on the server |

- Times are RFC 3339. Ids are UUIDs.

## Shapes

**Person**: `{"id", "name", "handle", "avatar_url"}`. `id` is EasyLife's id for the person (not the account service's).

**House**: `{"id", "name", "role", "member_count", "created_at"}`. `role` is the caller's: `owner` or `member`.

**Member**: a Person plus `{"role", "joined_at"}`.

**HouseCard**: what someone outside a house may see of it: `{"id", "name", "owner": Person, "member_count"}`.

**JoinState**: where someone stands with a house: `none`, `invited` (the owner invited them), `requested` (they asked through the link) or `member`.

**Link**: `{"code", "url", "expires_at"}`. `url` is `https://easylife.nelsul.com/join/<code>`: a page that hands the code to the app as `easylife://join/<code>`.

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

## Joining a house

People get into a house in two ways:

- **Invite**: the owner invites one of their friends (at the account service). The friend sees the invite and accepts or declines.
- **Link**: the owner shares the house's link. Whoever opens it, signed in, asks to join, and the owner approves or declines. A link works for 7 days; a new link replaces the old one.

When both sides already want it, the person is let in at once: inviting someone who asked through the link, or someone invited opening the link.

### The owner's side

#### `GET /houses/{id}/friends`
`{"friends": [{"account_id", "name", "handle", "avatar_url", "state"}]}`: the owner's friends, each with their JoinState in this house. Owner only.

#### `POST /houses/{id}/invites`
Body `{"account_id"}` (a friend's account id, from the list above). `{"person": Person, "state"}`: `invited`, or `member` when they had already asked through the link. Owner only.

#### `DELETE /houses/{id}/invites/{userId}`
Takes back an unanswered invite (`userId` is the Person id from `/waiting`). `204`. Owner only.

#### `GET /houses/{id}/waiting`
`{"invites": [Person + "created_at"], "requests": [Person + "created_at"]}`: unanswered invites and requests, oldest first. Owner only.

#### `POST /houses/{id}/requests/{userId}/approve`
Lets in someone who asked through the link. `204`. Owner only.

#### `DELETE /houses/{id}/requests/{userId}`
Turns a request down. `204`. Owner only.

#### `GET /houses/{id}/link`
`{"link": Link}`, or `{"link": null}` when there is none or it expired. Owner only.

#### `POST /houses/{id}/link`
Makes a new link, valid for 7 days; the old one stops working. `201` with the Link. Owner only.

#### `DELETE /houses/{id}/link`
Turns the link off. `204`. Owner only.

### The other side

#### `GET /invites`
`{"invites": [{"house": HouseCard, "invited_by": Person, "created_at"}]}`: the caller's unanswered invites, newest first.

#### `POST /invites/{houseId}/accept`
Joins the house. `200` with the House.

#### `DELETE /invites/{houseId}`
Declines the invite. `204`.

#### `GET /join/{code}`
`{"house": HouseCard, "state"}`: the link's house and where the caller stands. `link_expired` when the link no longer works (members and invited people still get the card).

#### `POST /join/{code}`
Asks to join. Same answer as above, with `state` `requested` (or `member`, when the caller was already invited).

#### `DELETE /requests/{houseId}`
Takes back the caller's own request. `204`.

### The link's page

`GET https://easylife.nelsul.com/join/{code}` (outside `/api`, no login) is an HTML page, in Portuguese or English by `Accept-Language`, with a button that opens `easylife://join/{code}` in the app. It says nothing about the house.
