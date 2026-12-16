# AGENTS.md

Guide for AI coding agents working in this repo.

## The project

**EasyLife** helps a household with its groceries: what is still in the fridge and pantry, what to buy at the market, how much each thing cost at each market, what to cook with what's at home, and photos of the food people made and ate, shared with friends like a WhatsApp status. The owner is Nelson.

Status: built so far, in the API and the iOS and Android apps: sign-in through the account service, houses and their members (invites and links), the stock and the shopping list (live between the house's people), places, food icons and item photos, receipts and prices, stock from a photo, push notifications, recipes and the food status. The design is on a claude.ai canvas; its page with the mix of proposals A and B is the **approved** look. The app icon is chosen (below).

| Part | What | Stack |
|---|---|---|
| `api/` | JSON API. The contract with the apps is [api/API.md](api/API.md) | Go, chi, pgx, PostgreSQL 17, Clean Architecture (below) |
| `ios/` | The iOS app (built first). See [ios/README.md](ios/README.md) | Swift 6, SwiftUI, iOS 16+, XcodeGen; `EasyLifeKit` (API, login, Keychain) |
| `android/` | The Android app, 1:1 with iOS. See [android/README.md](android/README.md); the choices made for it, to review: [docs/android-decisions.md](docs/android-decisions.md) | Kotlin, Jetpack Compose, Android 11+ (minSdk 30); `:core` (API, login, Keystore), `:shared`, one module per feature |
| `design/` | The app icon and the food icons (below) | SVG |
| `.github/workflows/` | `ci.yml` (the required `check` job: gofmt, vet, tests with a Postgres, Docker build), `deploy.yml` (the API to production) | GitHub Actions |

- **Repo:** `github.com/nelsul/easylife`, **public**, cloned at `~/dev/easylife`.
- **Production:** `https://easylife.nelsul.com`, on the Hostinger VPS, following the standard in `~/dev/hostinger/README.md` (protected `main`, `check` job, `production` environment, deploy over SSH with a locked key). Ports on the server: API `127.0.0.1:3700`, Postgres `127.0.0.1:5439`.
- **Storage:** the Cloudflare R2 bucket `easylife` (S3 API) for food photos, receipt photos and recipe photos. The `production` environment has `S3_ENDPOINT`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` (secrets) and `S3_BUCKET` (a variable). Nelson's copy of the keys is in `~/dev/hostinger/.env` (`EASYLIFE_R2_*`).
- **AI:** Gemini, with the same key as Games Night: the `GEMINI_API_KEY` secret in `production`. The model is `gemini-3.8-flash` (`GEMINI_MODEL` overrides it). Locally, export `GEMINI_API_KEY` before `./dev.sh` to read receipts; never write it in a file in the repo.
- **Push notifications:** yes (invites, requests to join, approvals, items about to expire). Nelson approved the Push Notifications capability for the iOS app; the server sends with the same APNs key (.p8) as Albums (`APNS_KEY`, `APNS_KEY_ID`, `APNS_TEAM_ID` in `production`; Nelson's copy in `~/dev/hostinger/secrets/`). Pushes carry a String Catalog key (`push.*`), so the words live in the app in both languages. The expiring notice goes out once a day from 9:00, São Paulo time.
- **Login, profiles and friends:** the shared account service, **accounts.nelsul.com** (`github.com/nelsul/accounts`). The app logs in there and sends its session as `Authorization: Bearer`; the API asks the account service's internal API whose session it is and keeps a local `users` row per account. Friends come from there too. Never store passwords, login codes or profile edits here. `~/dev/albums/api/accounts.go` is a working example.
- **Email:** none for now. Login codes are sent by the account service. It doesn't know the app id `easylife` yet (its login email is the plain one), and its messages are only in Portuguese.

## Features

- **Houses.** A person creates a house and brings others in (family, partner) in two ways: the owner **invites a friend** (friends from the account service), who **accepts or declines**; or the owner shares the house's **link**, and whoever opens it **asks to join** and the **owner approves**. A link works for **7 days** (a new one replaces it). It opens a page on `easylife.nelsul.com/join/<code>` that hands the code to the app through the `easylife://` scheme (no Universal Links). A person can be in **several houses** and switches between them in the app; each house has its own stock, shopping list and spending. Roles: the **owner** invites and removes people and deletes the house; **members** edit stock, the list and receipts.
- **Stock** (fridge and pantry). Each item can have quantity, unit and expiry date, **all optional**. Items are added by hand or from a **photo** (of the fridge, pantry or groceries) read by AI: the AI lists what it sees, the person picks what to add (items the house already has start unticked), and the photo isn't kept. An item is **running low** when it falls below its **optional minimum quantity**, or when anyone in the house **marks it by hand**. It is **expiring** this many days before its date: **3 by default, set per house** by the owner.
- **Places**: every house has a **fridge, a freezer and a pantry**, and people **add their own** (a name). Deleting a place keeps its items, in no place.
- **Categories**: the five food ones (produce, dairy and eggs, meat and fish, pantry, drinks) and **cleaning, hygiene and other**.
- **Food icons.** Every item shows an icon from the app's own set of food icons (flat drawings, a background colour per category), which will keep growing. If none fits, the person picks an **emoji** or uses **their own photo**.
- **Shopping list**, shared by the house and updated in **real time**: when someone ticks an item, everyone with the list open sees it at once (two people in the same market). Finishing a trip **without a receipt asks** whether the items in the cart go into the stock or only leave the list.
- **Receipts and price history.** A receipt comes in as a **photo** (read by AI, any state) or by the **NFC-e QR code** (the receipt fetched from SEFAZ; the API reads only the listed SEFAZ hosts, and the AI only sorts the page's exact text into fields). Each state has its own SEFAZ site: start with **Amazonas, São Paulo and Paraná** (Nelson said "Curitiba"), others later. Every purchase keeps its market, items and prices, so prices can be compared over time and **by market**. After a receipt is read, the person **reviews** the items; on confirming, they go into the stock and leave the shopping list. **The receipt photo is kept only until the review** (confirmed or discarded), or 7 days for drafts nobody reviews: receipts carry personal data. The AI names each item the way the house already does (it gets the house's names), so the price history keeps one name per product. The home screen shows the month's spending; it opens the prices by market and each product's history.
  - **Price base**: average prices per product per market over the **last 90 days**, from **every house's receipts, anonymously**: markets are matched by CNPJ, and other houses' prices count only when at least **2 other houses** bought the product there (else a house sees only its own). A product is recognised by a **generic name the AI gives** ("Leite integral 1 L"), made the same for the same **barcode (EAN/GTIN)** when the receipt shows one.
  - On the shopping list the app shows, per item, the **cheapest market and its estimated price**, the **best single market for the whole list** (with its estimated total), and the **list's estimated total**.
- **Recipes** suggested from what's in the stock, with step-by-step instructions, from **EasyLife's own recipe base**; when nothing fits, **AI generates** one.
  - Every recipe has its **author**. People write their recipes and add **photos** of them.
  - **Recipe admins** approve or decline a recipe as a whole (text and photos) to make it **public**. They can also delete recipes that make no sense.
  - People in the **same house** as the author always see the author's recipes, whether pending, approved or declined.
  - **AI recipes** go to the admins' approval queue like any other.
  - Nelson (`@nelsul`) is the first admin, set by configuration (`RECIPE_ADMINS`, handles); admins can make other people admins in the app.
  - **Editing** a recipe sends it back to approval: it leaves the public list until an admin approves it again (its house still sees it). Adding a photo does too.
  - An AI recipe's author is **the person who asked** for it, marked as made by AI; they can edit it and add photos.
  - **Suggestions** rank recipes by how many of their ingredients the house has, say what's missing, and offer to put the missing ones on the shopping list.
  - Up to **10 photos** per recipe.
- **Food status.** Photos of food people made or ate, visible to friends for **24 hours**, like a WhatsApp status. Each person has a saved list of friends who can see their posts, and can change who sees a single post.
  - Until the person changes it, **all their friends** see their posts; the saved choice is all friends, all except some, or only some (new friends are in for "all" and "all except").
  - A post has the photo, an optional **caption** (up to 150 characters) and an optional **link to a recipe**.
  - Friends can **react with an emoji** and **reply with text**; only the author sees reactions and replies. The author sees **who viewed** each post.
  - After 24 hours the post, its photo, views, reactions and replies are **deleted for good**.
- **Settings** (the profile photo on the home screen opens them): the person changes their **profile photo** (camera or library; it's stored by the account service, so it's the same in every nelsul.com app) and the app's **language** (the iPhone's, Português or English; iOS applies it when the app next opens, and pushes follow the iPhone's language). Signing out is there too.
- **Adding from a photo**: before adding, each item the AI found shows its **amount**, with – and + (a step that fits the unit) and a tap on the number for the exact amount and unit.

## Rules

### Ask, don't assume

Nelson wants to be asked whenever something isn't decided. If a choice isn't written here or in the code, ask before building it. Record each answer here (or in `docs/adr/`) so it isn't asked twice.

### Secrets and privacy (most important)

- **Never commit or print secrets:** `.env`, tokens, API keys (Gemini, R2), database passwords, server addresses, SSH keys, signing keys. The repo is **public**.
- Never put real people's emails, names or photos in code, tests, commits, issues or PRs. Test people use `@example.test`.
- Receipts carry personal data (CPF, card digits, the market's address). Don't log their contents, and don't commit real receipts.
- Before every push, check the diff and new files for anything secret-looking.

### Workflow

- Work on a branch and open a PR; never push to `main`. Merge with squash.
- **Merging a PR that touches `api/`, the `Dockerfile`, `docker-compose.yml` or the workflows deploys to production.** Treat a merge as a deploy. Migrations run when the API starts; never run them against production from a laptop.
- Test locally first (below).
- `deploy.yml` runs CI, ships `api/`, the `Dockerfile`, `docker-compose.yml` and a `.env` built from the `production` environment's secrets (`POSTGRES_PASSWORD`, `ACCOUNTS_TOKEN`, `DEPLOY_*`) to the VPS, where `~/bin/deploy-easylife` rebuilds the containers in `~/apps/easylife`; then it checks `https://easylife.nelsul.com/api/health`. A new secret goes into the workflow's `.env` step and `docker-compose.yml`.

### Test locally first

```bash
docker compose -f docker-compose.dev.yml up -d           # Postgres on :5439, SeaweedFS S3 on :8339
docker compose -f accounts.dev.yml up -d --build         # account service on :8092 (internal :8093)
./dev.sh                                                 # API on :8102
curl -H 'Authorization: Bearer tok-ana' http://localhost:8102/api/houses
cd api && TEST_DATABASE_URL=postgres://easylife:easylife@127.0.0.1:5439/easylife go test ./...
```

- The local account service has test people Ana to Lia (`<handle>@example.test`), each with the fixed session `tok-<handle>`. Ana, Bruno, Carla and Davi are friends.
- `accounts.dev.yml` is a copy of the one in `nelsul/accounts` (shared by every nelsul.com app). Keep it the same.

### Language

- People read the apps in **Portuguese (pt-BR) and English**: the iOS app uses a String Catalog with both. API messages people see follow the request's `Accept-Language`, pt-BR by default.
- **Everything on GitHub is in English:** code, comments, docs, file names, commits, PRs, issues and the repo's description. Portuguese appears only in what people read in the apps (the iOS String Catalog, the API's messages in `api/internal/httpapi/messages.go`).

### API: Clean Architecture

The parts that call outside services must be swappable without touching the business rules. Dependencies point inward:

- **Domain:** entities and rules (house, member, stock item, shopping list, purchase, market, price, recipe, status post). No imports of HTTP, SQL, S3 or any vendor SDK.
- **Use cases:** one per action (read a receipt, confirm a purchase, suggest recipes...). They declare the **ports** (Go interfaces) they need.
- **Adapters:** implement the ports: Postgres repositories, R2 storage, the account service, the NFC-e/SEFAZ reader, and the AI providers.
- **HTTP:** handlers that decode requests, call a use case and encode the answer.

In the code:

| Folder | Layer |
|---|---|
| `api/internal/domain/` | Entities, rules and the errors people can be told about (`domain.Error`, by code) |
| `api/internal/usecase/` | The use cases and their ports (`ports.go`) |
| `api/internal/adapter/postgres/` | Repositories on Postgres; migrations in `migrations/NNN_name.sql` |
| `api/internal/adapter/accounts/` | The account service's internal API |
| `api/internal/httpapi/` | Routes, handlers, the JSON shapes and the messages in pt-BR and English (`messages.go`) |
| `api/cmd/easylife/` | `main`: reads the config and wires adapters into use cases |

| `api/internal/adapter/s3/` | Pictures in the R2 bucket (SeaweedFS locally) |
| `api/internal/adapter/gemini/` | The AI provider: receipts (photo and NFC-e text), stock photos and recipes, with a JSON Schema for each answer |
| `api/internal/adapter/sefaz/` | NFC-e pages from the listed SEFAZ hosts (AM, SP, PR) |
| `api/internal/adapter/imaging/` | Photos for storage: fitted and encoded as WebP |
| `api/internal/adapter/apns/` | Push notifications through APNs |

Tests: the rules with in-memory fakes in `usecase/`; the HTTP API against a real Postgres in `httpapi/` (skipped without `TEST_DATABASE_URL`).

- **Live changes** are Server-Sent Events from an in-memory hub (`httpapi/events.go`, the `usecase.Events` port): fine for the one API process in production. More processes would need a shared channel (Postgres `LISTEN`/`NOTIFY`).
- **Photos** go through the API: the apps send JPEGs (iOS can't write WebP), and `adapter/imaging` stores them as **WebP** (pure Go, libwebp in WebAssembly, no cgo), without metadata. Item photos at 512 px; recipe and status photos at 1600 px plus a **400 px thumbnail** (`?size=thumb`). They're read through a redirect to a short-lived link, and the iOS app keeps them in a **disk cache** (`UI/PhotoCache.swift`), emptied on sign-out. Item photos are kept when their item changes or goes; those stored as JPEG before keep their `.jpg` key.

The AI provider today is **Gemini**, behind ports such as a receipt reader, a stock photo reader and a recipe generator; Nelson may replace it. Only the adapter knows Gemini exists. The apps never call Gemini or hold its key: they send the photo to the API.

Other API rules:

- Keep the API contract in a doc in `api/` and update it with every endpoint change. Apps on people's phones run older versions: **add fields; don't rename or remove them.**
- Migrations are numbered SQL files, applied in order when the API starts. Add a new file; never edit one already on `main`.
- A house someone isn't in answers 404, the same as one that doesn't exist.

### iOS

- **One app.** **iOS 16 is the floor**: `ObservableObject` (no `@Observable`), no SwiftData, no `#Preview`; anything newer goes behind `if #available`, so recent iPhones get the iOS 26/27 features (Liquid Glass and newer APIs) and older ones a fallback.
- Bundle id `com.nelsul.easylife`. Edit `ios/project.yml`, never the generated `.xcodeproj`; run `xcodegen generate` after.
- Verify with `swift test` in `ios/EasyLifeKit`, a build of the `EasyLife` scheme with **zero warnings**, then the app on the iPhone SE simulator (375×667 pt) against the local stack, with a screenshot, in light and dark.
- Fonts: **Nunito** and **Inter** are bundled (SIL OFL, licences next to them in `ios/EasyLife/Resources/Fonts/`).
- Never log or print the session token; keep it in the Keychain.
- Never edit signing or the team ID, and add or change capabilities only when Nelson asks.
- **TestFlight**: "EasyLife by Nelsul" in App Store Connect, internal group "Amigos" (automatic distribution). How to upload a build: [ios/README.md](ios/README.md#testflight).

### Design

- **Minimalist**, with **light and dark** themes. The main colors are a **light green and a light blue** (pastel is fine).
- Touch targets at least 44 pt.
- **Approved look (the A+B mix):** white cards, the status row and lists grouped by category; coloured tiles with big numbers; big "receipt photo" and "NFC-e QR code" buttons; a floating tab bar with the receipt reader in the middle. Headings and numbers in **Nunito**, text in **Inter**.
- **Name:** written "EasyLife" in Nunito ExtraBold, "Easy" in the text colour and "Life" in green. The home screen shows the logo and the name at the top.
- **App icon: the shopping bag with a check** (option 2 on the canvas's logo board): a blue bag (`#2B5F8C`) with a white check and a green leaf (`#2F7A57`) sprouting from it, on a mint background (`#CFEBDD`).

### Newer iOS features

On the iPhones that have them (the app works without them on older ones):

- **Widgets** (`ios/EasyLifeWidgets`, iOS 16.1+): shopping list, items about to expire, the month's spending. They read a snapshot the app writes into the **App Group** `group.com.nelsul.easylife` (`ios/Shared/WidgetData.swift`, `App/WidgetSync.swift`) and never call the API or hold the session; a tap opens `easylife://open/list|stock|home`.
- **Siri and Shortcuts** (App Intents, `Intents/EasyLifeIntents.swift`): add to the list (Siri asks what: App Shortcut phrases can't hold free text), what's in the fridge, freezer or pantry, and what's on the list. Phrases in `Resources/<lang>.lproj/AppShortcuts.strings` (the `.xcstrings` form needs iOS 17).
- **Live Activity** (`App/LiveShopping.swift`): starts when the person puts the first item in the cart, follows the list while the app sees it change, ends on finishing the trip or an empty list. It isn't pushed by the server, so another person's ticks show when this phone's app next sees them.
- **On-device intelligence** (Foundation Models, iOS 26+ with Apple Intelligence, `Features/Stock/OnDeviceSuggest.swift`): when an item's name matches no icon by its words, the on-device model suggests the category, and an icon only when its own description names it.

### Design files

- `design/app-icon.svg`: the app icon, square and full-bleed (iOS rounds the corners itself).
- `design/icons/`: the food icons, one 64×64 SVG each, named by food in English (`apple.svg`, `beans.svg`). Each is drawn on a transparent background; the app puts it on its category's colour. To add one: draw it in the same flat style, run `ios/scripts/sync-icons.sh`, and add it to `ios/EasyLife/UI/FoodIcons.swift` with its category and its Portuguese and English names.
