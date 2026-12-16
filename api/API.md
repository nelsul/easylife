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
| `item_name` | 400 | An item needs a name of 1 to 80 characters |
| `bad_item` | 400 | A category, unit, icon, place, date or number the API doesn't take |
| `location_name` | 400 | A place needs a name of 1 to 40 characters |
| `built_in_location` | 409 | The fridge, freezer and pantry can't be renamed or deleted |
| `expiring_days` | 400 | The expiry warning is 0 to 30 days |
| `bad_photo` | 400 | A photo must be a JPEG of at most 1 MiB |
| `not_a_receipt` | 422 | Nothing that looks like a receipt was found |
| `receipt_added` | 409 | This receipt (same NFC-e access key) is already a purchase of the house |
| `nfce_state` | 400 | The QR code is from a state whose SEFAZ site isn't read yet (or isn't an NFC-e link) |
| `nfce_unavailable` | 502 | The SEFAZ site didn't answer |
| `ai_unavailable` | 503 | The AI couldn't read the receipt right now |
| `bad_receipt_photo` | 400 | A receipt or stock photo must be a JPEG of at most 4 MiB |
| `nothing_seen` | 422 | No grocery or household item was found in the photo |
| `bad_device` | 400 | A device token must be hex, 32 to 200 characters |
| `recipe_title` | 400 | A recipe needs a title of 1 to 80 characters |
| `bad_recipe` | 400 | A recipe needs 1–40 ingredients and 1–30 steps, within the limits |
| `recipe_photos` | 409 | A recipe has at most 10 photos |
| `author_only` | 403 | Only the recipe's author can do this |
| `admin_only` | 403 | Only recipe admins can do this |
| `empty_stock` | 422 | The AI needs something in the house's stock |
| `recipe_ai_unavailable` | 503 | The AI couldn't write a recipe now |
| `caption` | 400 | A status caption has at most 150 characters |
| `bad_audience` | 400 | The audience's mode is `all`, `except` or `only` |
| `no_audience` | 422 | Nobody would see the status |
| `bad_reaction` | 400 | Not one of the reactions offered |
| `reply` | 400 | A reply has 1 to 300 characters |
| `own_status` | 409 | People don't view, react to or reply to their own status |
| `bad_request` | 400 | The body isn't valid JSON |
| `server` | 500 | Something failed on the server |

- Times are RFC 3339. Ids are UUIDs.

## Shapes

**Person**: `{"id", "name", "handle", "avatar_url"}`. `id` is EasyLife's id for the person (not the account service's).

**House**: `{"id", "name", "role", "member_count", "created_at", "expiring_days"}`. `role` is the caller's: `owner` or `member`. `expiring_days` is how many days before its expiry date an item counts as expiring (3 by default).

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
The caller, as a Person, plus `recipe_admin` (bool): whether they review recipes.

### `GET /houses`
`{"houses": [House]}`: every house the caller is in, oldest first.

### `POST /houses`
Body `{"name"}`. Creates a house with the caller as its owner. `201` with the House.

### `GET /houses/{id}`
The House.

### `PATCH /houses/{id}`
Body `{"name"}`, `{"expiring_days"}` (0 to 30) or both. Owner only. `200` with the House.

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

## Stock and the shopping list

Any member of a house changes them. Every change is announced to the house (see "Live changes").

### Shapes

**Location**: `{"id", "kind", "name"}`. `kind` is `fridge`, `freezer` or `pantry` (every house has these three; the apps name them in the person's language, and `name` is empty) or `custom` (made by people, with a `name`).

**Item fields**, shared by stock and list items: `{"name", "category", "icon", "quantity", "unit"}`.

- `category`: `produce`, `dairy_eggs`, `meat_fish`, `pantry`, `drinks`, `cleaning`, `hygiene` or `other` (the default). Apps treat a category they don't know as `other`.
- `icon`: `icon:<name>` (one of the app's food icons, `design/icons/<name>.svg`), `emoji:<emoji>`, `photo:<id>` (a picture uploaded to the house, below) or empty.
- `quantity`: a number or `null`. `unit`: `un`, `g`, `kg`, `ml`, `l`, `pack`, `box`, `dozen`, `can`, `bottle` or empty.

**StockItem**: the item fields plus `{"id", "location_id", "expires_on", "min_quantity", "marked_low", "low", "expiring", "expired", "updated_at"}`.

- `location_id`: a Location's id, or `null` for none.
- `expires_on`: `YYYY-MM-DD` or `null`.
- `min_quantity`: a number or `null`. `marked_low`: set by hand.
- Worked out by the API: `low` (marked by hand, or `quantity` below `min_quantity`), `expiring` (expires within the house's `expiring_days`, or already did), `expired` (before today).

**ListItem**: the item fields plus `{"id", "in_cart", "stock_item_id", "added_by": Person, "created_at"}`. `stock_item_id` links the stock item it restocks, or is `null`.

### Places

#### `GET /houses/{id}/locations`
`{"locations": [Location]}`: the fridge, freezer and pantry first, then the house's own places by name.

#### `POST /houses/{id}/locations`
Body `{"name"}`. `201` with the Location.

#### `PATCH /houses/{id}/locations/{locationId}`
Body `{"name"}`. Custom places only (`built_in_location` for the others). `204`.

#### `DELETE /houses/{id}/locations/{locationId}`
Custom places only. Its items stay, with `location_id` `null`. `204`.

### Stock

#### `GET /houses/{id}/stock`
`{"items": [StockItem], "expiring_days"}`, by name.

#### `POST /houses/{id}/stock`
Body: the item fields plus `location_id`, `expires_on`, `min_quantity`, `marked_low`, all optional. `201` with the StockItem.

#### `PUT /houses/{id}/stock/{itemId}`
The same body; replaces every field. `200` with the StockItem.

#### `POST /houses/{id}/stock/{itemId}/low`
Body `{"low": true|false}`: marks or unmarks it as running low by hand. `200` with the StockItem.

#### `DELETE /houses/{id}/stock/{itemId}`
`204`.

#### `POST /houses/{id}/stock/photo`
Body: a JPEG of the fridge, a pantry shelf or the shopping (`Content-Type: image/jpeg`), at most 4 MiB. The AI lists what it sees; **nothing is added**. `200` with `{"items": [item fields + "location_id", "in_stock_id"]}`: `location_id` is the house's fridge, freezer or pantry when the photo shows one (else `null`), and `in_stock_id` is the stock item with the same name, when the house already has it. `nothing_seen` or `ai_unavailable` otherwise. The photo isn't kept.

#### `POST /houses/{id}/stock/batch`
Body `{"items": [stock item body]}` (at most 60): adds them all, checked like `POST /stock`. `201` with `{"items": [StockItem]}`.

#### `POST /houses/{id}/stock/{itemId}/to-list`
Puts it on the shopping list, linked to it (without a quantity), unless a list item already restocks it. `200` with that ListItem.

### The shopping list

#### `GET /houses/{id}/list`
`{"items": [ListItem]}`, oldest first.

#### `POST /houses/{id}/list`
Body: the item fields plus `stock_item_id` (optional). `201` with the ListItem.

#### `PUT /houses/{id}/list/{itemId}`
The same body; replaces every field. `200` with the ListItem.

#### `POST /houses/{id}/list/{itemId}/cart`
Body `{"in_cart": true|false}`. `204`.

#### `DELETE /houses/{id}/list/{itemId}`
`204`.

#### `POST /houses/{id}/list/finish`
Body `{"to_stock": true|false}`. Takes every item in the cart off the list. With `to_stock`, each also goes into the stock: onto the stock item it restocks, else onto one with the same name (ignoring case), else as a new item (in no place). On an existing item, the quantity is added when the units match and replaced when they don't, and `marked_low` is cleared. The apps ask which the person wants. `{"finished": <items>}`.

### Photos

The apps upload JPEGs; the API stores WebP (lossy, quality 78, without the photo's metadata), a third to half the size. Item photos are fitted in 512 px; recipe and status photos in 1600 px, plus a 400 px thumbnail. A stored picture never changes (a new one gets a new id), so the apps cache them on disk by id. An image the API can't decode, or over 40 megapixels, is `bad_photo`.

#### `POST /houses/{id}/photos`
Body: a JPEG (`Content-Type: image/jpeg`), at most 1 MiB. The apps send a 512 px square. `201` with `{"id", "icon"}`, where `icon` is `photo:<id>`, ready for an item.

#### `GET /houses/{id}/photos/{photoId}`
A `302` to a link that works for an hour. Members only. Pictures are kept when their item changes or goes (a list item and its stock item may share one).

## Live changes

#### `GET /houses/{id}/events`
Server-Sent Events (`text/event-stream`) for one house, members only. Each change sends `event: <topic>` with `data: {}`, where `topic` is `stock` (places and stock), `list` or `house`; the app reloads that part. The stream starts with `: connected` and sends `: ping` every 25 seconds. When it drops, the app reconnects and reloads everything, since changes may have been missed.

## Receipts, purchases and prices

A receipt comes in as a photo (read by AI) or by its NFC-e QR code (the receipt fetched from the state's SEFAZ site: Amazonas, São Paulo and Paraná for now). Either way it becomes a **draft** the house reviews; confirming it makes a **purchase**. A draft's photo is kept only until the draft is confirmed or discarded, or for 7 days when nobody reviews it.

### Shapes

**Market**: `{"id", "cnpj", "name"}`. `cnpj` is 14 digits or empty. `id` is missing on drafts.

**ReceiptLine**: the item fields plus `{"raw_name", "unit_price", "total_price", "to_stock"}`. `raw_name` is the line as printed; `name` is what people call the product, and keys the price history. `unit_price` is the price of one unit of `quantity`, or `null`. `to_stock`: on confirming, the item goes into the stock.

**Draft**: `{"id", "source", "market": Market, "purchased_at", "total", "has_access_key", "has_photo", "lines": [ReceiptLine], "created_by": Person, "created_at"}`. `source` is `photo` or `nfce`. `purchased_at` and `total` may be `null` when the receipt doesn't show them.

**Purchase**: `{"id", "source", "market": Market, "purchased_at", "total", "item_count", "created_by": Person}`.

**Price**: `{"purchase_id", "market": Market, "purchased_at", "quantity", "unit", "unit_price", "total_price"}`.

### Reading

#### `POST /houses/{id}/receipts/photo`
Body: a JPEG of the receipt (`Content-Type: image/jpeg`), at most 4 MiB. The apps send about 1600 px on the long side. Reading takes a few seconds. `201` with the Draft. `not_a_receipt`, `receipt_added` (its access key is printed and already used) or `ai_unavailable` otherwise.

#### `POST /houses/{id}/receipts/nfce`
Body `{"url"}`: the QR code's link. `201` with the Draft (`has_access_key` true). `nfce_state`, `nfce_unavailable`, `receipt_added` or `ai_unavailable` otherwise.

#### `GET /houses/{id}/receipts`
`{"drafts": [Draft]}`, newest first: receipts waiting for review.

#### `GET /houses/{id}/receipts/{draftId}`
The Draft.

#### `GET /houses/{id}/receipts/{draftId}/photo`
A `302` to the draft's photo (for an hour), while the draft waits. `not_found` without one.

#### `POST /houses/{id}/receipts/{draftId}/confirm`
Body `{"market_name", "purchased_at", "lines": [ReceiptLine]}`: the reviewed receipt (lines may be edited or removed). Every line is stored for the price history. Lines with `to_stock` go into the stock the way finishing a shopping trip does, and take off the shopping list an item with the same name (or one restocking the same stock item). The total is the receipt's own when no line was removed, else the lines' sum. The draft and its photo go. `201` with the Purchase.

#### `DELETE /houses/{id}/receipts/{draftId}`
Discards the draft and its photo. `204`.

### Purchases and prices

#### `GET /houses/{id}/purchases`
`{"purchases": [Purchase]}`, newest first (up to 200).

#### `GET /houses/{id}/purchases/{purchaseId}`
`{"purchase": Purchase, "items": [{"raw_name", item fields, "unit_price", "total_price"}]}`.

#### `GET /houses/{id}/prices?q=`
`{"products": [{"name", "category", "icon", "markets": [Price]}]}`: every product bought whose name contains `q` (all for an empty one), most recently bought first, each with its latest price at every market, cheapest unit price first.

#### `GET /houses/{id}/prices/history?name=`
`{"name", "prices": [Price]}`: every price paid for a product (name ignoring case), newest first.

#### `GET /houses/{id}/spending?month=YYYY-MM`
`{"month", "total", "purchases", "markets"}`: what the house spent in a month (this one by default), on the server's calendar.

Live changes add the topic `purchases`, sent when a receipt is confirmed.

## Push notifications

The phone registers its APNs token after sign-in, and drops it on sign-out. The server sends:

| `kind` | To | When |
|---|---|---|
| `invited` | the person invited | the owner invites a friend |
| `join_request` | the owner | someone asks to join through the link |
| `join_approved` | the person who asked | the owner lets them in |
| `expiring` | everyone in the house | once a day from 9:00 (São Paulo time), for items that started expiring (each item once per expiry date) |
| `recipe_approved`, `recipe_declined` | the recipe's author | an admin reviews it (not the author's own review); a decline carries the note |
| `status_reaction`, `status_reply` | the status's author | a friend reacts (not when taking a reaction back) or replies; a reply carries its text |

The words are in the app: `aps.alert` carries a `loc-key` of the app's String Catalog (`push.invited`, `push.join_request`, `push.join_approved`, `push.expiring.one`, `.two`, `.many`, `push.recipe_approved`, `push.recipe_declined`, `.note`, `push.status_reaction`, `push.status_reply`) and its `loc-args` (names, the house, how many more, the recipe, the emoji or text), so iOS shows them in the phone's language. Next to `aps` are `kind` and whichever of `house_id`, `recipe_id` and `post_id` applies, for the screen a tapped push opens; `thread-id` is the first of them.

### `POST /me/devices`
Body `{"token": "<hex>", "sandbox": true}`: `sandbox` for builds signed for development (from Xcode), whose tokens belong to APNs's sandbox. A token belongs to one person: registering it again moves it. `204`, or `bad_device`.

### `DELETE /me/devices/{token}`
On sign-out, before the session ends. `204`.

## Recipes

The recipe base. Every recipe has an author and waits for an admin's approval to be public. The author and the people who share a house with the author always see it; admins see the queue. Editing a recipe, or adding a photo, sends it back to approval. Admins are the handles in `RECIPE_ADMINS` (the server's settings) plus the people they name in the app.

### Shapes

**Recipe**: `{"id", "title", "summary", "servings": int|null, "minutes": int|null, "ingredients": [{"name", "amount", "optional": bool}], "steps": [string], "photos": [photo id], "author": Person, "status": "pending"|"approved"|"declined", "by_ai": bool, "decline_note", "mine": bool, "created_at", "updated_at"}`. Limits: title 80 characters, summary 300, 1–40 ingredients (name 60, amount 40), 1–30 steps (1,000 each), servings ≤ 50, minutes ≤ 1,440, 10 photos.

**Recipe body**: `{"title", "summary", "servings", "minutes", "ingredients", "steps"}`; empty ingredients and steps are dropped.

### The base

#### `GET /recipes?q=`
`{"recipes": [Recipe]}`: what the caller may see, newest first, the title containing `q` when given (at most 200).

#### `POST /recipes`
A recipe body. `201` with the Recipe, `pending`.

#### `GET /recipes/{id}` · `PUT /recipes/{id}` · `DELETE /recipes/{id}`
Reading needs to see it (else `not_found`). `PUT` (a recipe body, the author only) answers the Recipe, back to `pending`. `DELETE`: the author or an admin; its photos go too. `204`.

#### `POST /recipes/{id}/photos`
A JPEG (`Content-Type: image/jpeg`, at most 4 MiB; the app sends ~1600 px). The author only; an approved recipe goes back to `pending`. `201` with the Recipe, or `recipe_photos`.

#### `GET /recipes/{id}/photos/{photoId}` · `DELETE /recipes/{id}/photos/{photoId}`
`GET` redirects (`302`) to a short-lived link, for whoever sees the recipe; `?size=thumb` for the 400 px thumbnail. `DELETE`: the author. `204`.

### For a house

#### `GET /houses/{id}/recipes/suggestions`
`{"suggestions": [{"recipe": Recipe, "have": [ingredient names], "missing": [ingredient names]}]}`: the recipes the caller may see that use something the house has, fewest missing first, then most in hand (at most 50). An ingredient is in hand when its name and a stock item's name contain one another as whole words, ignoring case, accents and plural s ("Leite" and "Leite integral"); expired items don't count. Optional ingredients, water and salt are in neither list.

#### `POST /houses/{id}/recipes/generate`
Body `{"hint": "light dinner"}` (optional, at most 200 characters). The AI writes a recipe with the house's stock, the expiring items first, in the request's language. It is the caller's, `by_ai`, `pending`. `201` with the Recipe; `empty_stock` or `recipe_ai_unavailable`. Takes 10–20 s.

### Admins

#### `GET /recipes/review`
The queue: `{"recipes": [Recipe]}`, pending, oldest first. Admins only.

#### `POST /recipes/{id}/approve` · `POST /recipes/{id}/decline`
Admins only. `decline` takes `{"note": "..."}` (at most 300 characters), which the author sees. Both answer the Recipe.

#### `GET /recipes/admins`
`{"admins": [{"person": Person, "configured": bool}]}`. Configured admins (in `RECIPE_ADMINS`, once they've signed in) can't be removed here. Admins only.

#### `POST /recipes/admins` · `DELETE /recipes/admins/{userId}`
`POST {"handle": "@ana"}` names someone who has signed in to EasyLife (`201` with the Person, or `not_found`). `DELETE` takes the role away (`204`; `not_found` for a configured admin). Admins only.

## Food status

Photos of food friends see for 24 hours, then deleted for good with their views, reactions and replies. Friends are the account service's. Who sees a person's posts is their saved **audience**: all friends (until they choose), all except some, or only some (by account id); a post can have its own.

### Shapes

**StatusPost**: `{"id", "author": Person, "caption", "recipe": {"id", "title"}|null, "created_at", "expires_at", "seen": bool, "reaction": emoji|"", "view_count": int}`. `recipe` shows only when the person asking may see the recipe; `seen` and `reaction` are theirs; `view_count` comes only on their own posts.

**Audience**: `{"mode": "all"|"except"|"only", "people": [account id]}`.

### Endpoints

#### `GET /status`
`{"mine": [StatusPost], "friends": [{"person": Person, "posts": [StatusPost], "unseen": int, "latest": time}]}`: the caller's live posts and the ones shared with them, oldest first within a person; friends with something unseen first, then the newest.

#### `POST /status`
`multipart/form-data`: `photo` (a JPEG, at most 4 MiB; the app sends ~1600 px), and optional `caption`, `recipe_id` (a recipe the caller may see) and `audience` (Audience JSON, for this post only). `201` with the StatusPost; `no_audience` when nobody would see it.

#### `GET /status/audience` · `PUT /status/audience`
`GET` answers the saved Audience plus `"friends": [{"account_id", "name", "handle", "avatar_url"}]`. `PUT` takes an Audience (`204`).

#### `GET /status/{id}/photo`
Redirects (`302`) to a short-lived link, for the author and the post's viewers while it lives; `?size=thumb` for the 400 px thumbnail (the circles).

#### `POST /status/{id}/seen` · `PUT /status/{id}/reaction` · `POST /status/{id}/replies`
A viewer saw the post; reacts with `{"emoji"}` (one of 😋 ❤️ 🔥 👏 😂 😮; `""` takes it back); replies with `{"text"}` (`201` with `{"id", "person", "text", "at"}`). Only the author sees reactions and replies. Not on one's own posts (`own_status`).

#### `GET /status/{id}/activity`
The author only: `{"views": [{"person", "at", "reaction"}], "replies": [{"id", "person", "text", "at"}]}`.

#### `DELETE /status/{id}`
The author takes the post down at once. `204`.

## The price base

Every confirmed receipt feeds an anonymous price base. Each purchase line keeps the product's barcode (GTIN, when the receipt shows a valid one) and a generic name the AI gives it ("Leite integral 1 L", "Arroz branco 5 kg", "Tomate"); a barcode already known takes the generic name most lines gave it. Prices are grouped by that generic name (ignoring case, accents and plural s) and by market. Neither field is sent to or taken from the apps: confirming keeps what the reading found for each printed line.

- **Window**: purchases of the last 90 days.
- **Markets**: those known by CNPJ, shared by every house; a market without a CNPJ counts only for its house.
- **Privacy**: other houses' prices for a product at a market count only when at least **2 other houses** bought it there; otherwise a house sees only its own. Nobody sees whose prices they are.
- A line's price is its unit price, or its total when it was one unit.

### `GET /houses/{id}/list/prices`
Prices the house's shopping list. Each item is the product the house last bought under that name; otherwise the generic product whose name contains all the item's words with the fewest extra words (a package measured like the list's unit first), then the most bought.

```json
{"estimate": 30.12, "covered": 3, "of": 4,
 "items": [{"item_id": "…", "product": "Leite integral 1 L", "cost": 9.78,
   "markets": [{"market": {"id", "cnpj", "name"}, "price": 4.89, "unit": "un", "samples": 4}]}],
 "markets": [{"market": {"id", "cnpj", "name"}, "total": 32.07, "covered": 3}]}
```

- `items[].markets`: cheapest first, in the unit most of the product's prices use (`kg`, `l`, `un`, or "").
- `cost`: the list's amount at the cheapest market. That is the quantity times the price when the units agree, or the amount over the package size in the generic name ("2 l" of "Leite integral 1 L" is 2); otherwise one.
- `markets`: what the list would cost at each market, for the items it has prices for. The best single market comes first: the most items, then the lowest total.
- `estimate`: the sum of the items' `cost`, buying each where it's cheapest, for `covered` of the list's `of` items.
