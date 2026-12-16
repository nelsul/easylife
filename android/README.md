# Android

EasyLife for Android, **1:1 with the iOS app** (`ios/`): the same screens, the same words (from the
iOS String Catalog), the same look. Kotlin, Jetpack Compose, Android 11+ (minSdk 30), compile and
target SDK 37. One Gradle project:

| Module | Package | What |
|---|---|---|
| `:core` | `com.nelsul.easylife.core` | No Compose. The API client (`Api`, `Accounts`: every call of `ios/EasyLifeKit`), the models of `api/API.md`, `Http`/`ApiError`, the session in the Android Keystore (`TokenStore`), the house's live events (`houseEvents`), the text (`t()`, `Strings`), the language (`AppLanguage`), number/money/date formats (`Formats`), links (`joinCode`, `openTarget`) |
| `:shared` | `com.nelsul.easylife.shared` | What every screen uses: the theme (`Theme`, `Type`, fonts), the components (`Components.kt`), the food icons (`FoodIcons.kt`), photos (`Photos`, `ApiImage`, `PhotoJpeg`, pickers), the navigation contract (`Navigation.kt`), the app state (`AppModel`, `HouseStore`) |
| `:feature:home` | `…feature.home` | `HomeView` (depends on `:feature:status` for the status strip) |
| `:feature:stock` | `…feature.stock` | `StockView`, `ItemEditor` (stock and list items), `IconPicker`, `StockPhotoView`, `PlacesView` |
| `:feature:list` | `…feature.list` | `ShoppingListView`, `ListPricesView` |
| `:feature:receipts` | `…feature.receipts` | `ReceiptScanner`, `ReceiptReview`, `PricesView` (has CameraX and ML Kit barcode scanning) |
| `:feature:recipes` | `…feature.recipes` | `RecipesView`, `RecipeDetailView` |
| `:feature:status` | `…feature.status` | `StatusModel`, `StatusPages`, `StatusStrip`, `StatusComposer`, `StatusViewer` |
| `:feature:houses` | `…feature.houses` | `NewHouseView`, `JoinView`, `PeopleView` |
| `:feature:settings` | `…feature.settings` | `SettingsView` |
| `:app` | `com.nelsul.easylife` | The application (`com.nelsul.easylife`, debug `.debug`): `MainActivity`, the shell (`MainTabs`: the floating tab bar), `LoginView`, the routes (`Routes.kt`), deep links, the launcher icon |

The feature modules hold **placeholders with their final signatures** until each is ported from
`ios/EasyLife/Features/<Name>/`. Features depend on `:shared` (which brings `:core`), never on each
other (except home → status); they open each other's screens through routes (below).

## Build

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
cd android
cp local.properties.example local.properties    # then set sdk.dir (and the local stack, below)
./gradlew :core:testDebugUnitTest :app:assembleDebug   # the checks: tests, and the app with zero Kotlin warnings
./gradlew :feature:stock:compileDebugKotlin           # only one feature module (and what it needs)
./gradlew :app:assembleRelease                        # minified, points to production
```

- **Warnings are errors** in every module (`allWarningsAsErrors`): fix them, don't suppress them.
- Release builds are signed with the real key when `android/keystore.properties` exists (git-ignored,
  only on Nelson's Mac: `storeFile`, `storePassword`, `keyAlias`, `keyPassword`), else with this
  machine's debug key: it installs for testing, but a phone has to uninstall it before a build signed
  with the real key.
- Debug builds package only `arm64-v8a` and `x86_64` native code (the QR reader's), to install faster.

### Release key

There is no real key yet (see `docs/android-decisions.md`, item 3). To make one, once, on Nelson's Mac (keep the file and its password outside the repo, with a backup: losing it means phones must uninstall the app to update):

```bash
keytool -genkeypair -v -keystore ~/dev/hostinger/secrets/easylife-android.jks -alias easylife \
  -keyalg RSA -keysize 4096 -validity 10000
```

then `android/keystore.properties` (git-ignored):

```
storeFile=/Users/nelsul/dev/hostinger/secrets/easylife-android.jks
storePassword=…
keyAlias=easylife
keyPassword=…
```

## Against the local stack

With the stack running on the Mac (AGENTS.md, "Test locally first": API on 8102, account service on
8092, SeaweedFS on 8339), `local.properties` has:

```
apiBaseUrl=http://127.0.0.1:8102
accountsBaseUrl=http://127.0.0.1:8092
```

Debug builds read these (release builds always use `https://easylife.nelsul.com` and
`https://accounts.nelsul.com`) and allow plain HTTP to 127.0.0.1 and localhost only (`app/src/debug`). Forward the
ports to the emulator or a phone on USB, install, and start signed in as a test person:

```bash
adb reverse tcp:8102 tcp:8102 && adb reverse tcp:8092 tcp:8092 && adb reverse tcp:8339 tcp:8339
./gradlew :app:installDebug
adb shell am start -n com.nelsul.easylife.debug/com.nelsul.easylife.MainActivity --es devToken tok-ana
```

`--es devToken` works in debug builds only. Signing out of such a session ends it at the local account
service too: `docker restart nelsul-accounts-accounts-1` brings the test sessions back (the API trusts
its cached answer for a minute more). Or sign in with a test person's email
(`gabi@example.test`): the code is in the account service's output. Links:
`adb shell am start -a android.intent.action.VIEW -d easylife://join/<code> com.nelsul.easylife.debug`
(also `easylife://open/list`, `/stock`, `/home`).

## Contracts for feature authors

Read this, the iOS sources of your feature (`ios/EasyLife/Features/<Name>/`), and port them 1:1:
same layout, sizes, colours, words and behaviour. Work only in your module (`android/feature/<name>`);
if you think `:core` or `:shared` needs a change, say so rather than editing them (other features are
being written at the same time).

### State: `AppModel` and `HouseStore`

They mirror `ios/EasyLife/App/AppModel.swift` and `HouseStore.swift`, member for member.

- **`AppModel`**, one for the app, from a CompositionLocal (iOS `@EnvironmentObject`):
  `val model = LocalAppModel.current`. `me`, `houses`, `currentHouse`, `members`, `invites`,
  `store`, `error`, `phase`, `joinCode`, `tabRequest`, `peopleOf`, `recipeRequest`; actions `load()`,
  `open(house)`, `createHouse(name)`, `accept(invite)`, `decline(invite)`, `joined(houseId)`,
  `refreshHouse()`, `signOut()`.
- **`HouseStore`**, the open house, passed **as a parameter** to the screens that need it (iOS
  `@ObservedObject var store`): `StockView(store)`. `locations`, `stock`, `list`, `expiringDays`,
  `drafts`, `spending`, `loaded`, `error`, `lowOrExpiring`, `toBuy`, `inCart`, `houseId`; actions
  `save(StockItem|ListItem)`, `setLow`, `delete(StockItem|ListItem|Location)`, `putOnList(item|items)`,
  `isOnList`, `toggleCart`, `finishShopping(toStock)`, `addLocation`, `rename(location, name)`,
  `setExpiringDays`, `uploadPhoto(jpeg)`, `receiptsChanged()`, `run(topic) { ... }`. It follows the
  house's live events by itself while the app is in front.
- Their properties are **Compose state**: read them in a composable and it redraws when they change
  (no `collectAsState`). Their actions are **suspend functions**: call them from
  `val scope = rememberCoroutineScope()` → `scope.launch { store.toggleCart(item) }`, or
  `LaunchedEffect(...)` for iOS's `.task`. They catch errors into `error` (iOS's
  `self.error = error.localizedDescription`); the `HouseStore` actions answer `true` when they worked.
- A screen's own state is `remember { mutableStateOf(...) }` (iOS `@State`); a feature's own model
  class (like iOS's `RecipesModel`, `StatusModel`) is a plain class with `mutableStateOf` properties,
  kept with `remember { RecipesModel() }`.
- Calling the API directly (as iOS views do): `Api.recipes(query)`, inside `try { } catch (e: Exception)`.
  Use `e.messageToShow()` for the message: it is null for a cancellation (the screen went away; iOS
  `HTTP.cancelled`), and rethrow `CancellationException` (`if (e is CancellationException) throw e`).

### Navigation

`val nav = LocalNavigator.current` (`shared/Navigation.kt`):

| iOS | Android |
|---|---|
| `tab = .stock`, `model.tabRequest` | `nav.select(Tab.Stock)` |
| `.sheet { SettingsView() }` of another feature | `nav.open(Route.Settings)` |
| `.sheet { PlacesView(store:) }` of your own feature | `nav.present { PlacesView(store) }` |
| `NavigationLink { PriceHistoryView(...) }` | `nav.present(Presentation.Push) { PriceHistoryView(store, product) }` |
| `dismiss()`, a toolbar "Cancel"/"Close" | `nav.back()` (the system back does it too) |
| `.confirmationDialog`, `.alert` | `ConfirmDialog(...)` or Material's `AlertDialog` in your screen |
| `.fullScreenCover` (camera) | `rememberTakePhoto { uri -> }` (the camera app) |

The routes (`Route`), drawn by `:app` (`app/.../Routes.kt`) with the open house's store:

| Route | Screen (module) | Opened from |
|---|---|---|
| `Route.ReceiptScanner` | `ReceiptScanner(store)` (receipts) | the tab bar's middle button, the list |
| `Route.ReceiptReview(draft)` | `ReceiptReview(store, draft, done = nav::back)` (receipts) | home |
| `Route.Prices` | `PricesView(store)` (receipts) | home's spending tile |
| `Route.StockItemEditor(item?)` | `ItemEditor(store, stock = item)` (stock) | stock |
| `Route.ListItemEditor(item?)` | `ItemEditor(store, list = item)` (stock) | the list |
| `Route.IconPicker(icon, category, onChosen)` | `IconPicker(store, icon, category, onChosen)` (stock) | the item editor, a receipt line's editor |
| `Route.RecipeDetail(recipeId)` | `RecipeDetailView(id, null, null, false) {}` (recipes) | a status's recipe link |
| `Route.NewHouse` | `NewHouseView()` (houses) | home |
| `Route.Join(code)` | `JoinView(code)` (houses) | a house's link (the app opens it) |
| `Route.People(house)` | `PeopleView(house)` (houses) | home's house card |
| `Route.Settings` | `SettingsView()` (settings) | home's avatar |

Every presented screen fills the window over the tabs, on `Theme.bg`, and slides up (or in from the
side for `Presentation.Push`). Start it with `SheetScaffold(title, leading, trailing) { ... }`: the
iOS inline navigation bar (title in Nunito 17 bold; `leading` defaults to "Close" → `nav.back()`;
`BarButton(t("Save"), enabled, bold = true) { ... }` for the confirming one), inside the safe area.
Tabs (`HomeView`, `StockView`, `ShoppingListView`, `RecipesView`) draw under the status bar
themselves (`Modifier.statusBarsPadding()`), use `LargeTitle(t("Stock"))` for iOS's large title, and
end their scrolling content with `TabBarClearance()` (or `contentPadding` of `tabBarClearance()`) so
the last row scrolls clear of the floating bar. The bar hides while the keyboard is up.

The placeholder signatures, final (`:app` already calls them):

```kotlin
// :feature:home
@Composable fun HomeView()
// :feature:stock
@Composable fun StockView(store: HouseStore)
@Composable fun ItemEditor(store: HouseStore, stock: StockItem?)     // call with the name: stock = ...
@Composable fun ItemEditor(store: HouseStore, list: ListItem?)       // list = ...
@Composable fun IconPicker(store: HouseStore, icon: ItemIcon, category: ItemCategory, onChosen: (ItemIcon, ItemCategory) -> Unit)
@Composable fun StockPhotoView(store: HouseStore)
@Composable fun PlacesView(store: HouseStore)
// :feature:list
@Composable fun ShoppingListView(store: HouseStore)
@Composable fun ListPricesView(prices: ListPrices, names: Map<String, String>)
// :feature:receipts
@Composable fun ReceiptScanner(store: HouseStore)
@Composable fun ReceiptReview(store: HouseStore, draft: ReceiptDraft, done: () -> Unit)
@Composable fun PricesView(store: HouseStore)
// :feature:recipes
@Composable fun RecipesView(store: HouseStore?)
@Composable fun RecipeDetailView(recipeId: String, missing: List<String>?, store: HouseStore?, isAdmin: Boolean, changed: () -> Unit)
// :feature:status
class StatusModel { var mine; var friends; var error; suspend fun load() }   // already real
data class StatusPages(val person: Person, val posts: List<StatusPost>, val mine: Boolean)
@Composable fun StatusStrip(status: StatusModel, me: Person?)
@Composable fun StatusComposer(posted: () -> Unit)
@Composable fun StatusViewer(pages: StatusPages, changed: () -> Unit)
// :feature:houses
@Composable fun NewHouseView()
@Composable fun JoinView(code: String)
@Composable fun PeopleView(house: House)
// :feature:settings
@Composable fun SettingsView()
```

Keep these signatures (other modules call them); add anything else you need inside your module.

### Text: `t()`

Every word people read comes from the iOS String Catalogs (`ios/EasyLife/Resources/Localizable.xcstrings`
and the kit's), turned into `core/src/main/assets/strings.json` by `python3 android/scripts/sync-strings.py`.
**Use the iOS key verbatim**, format specifiers included:

```kotlin
Text(t("Running low or expiring"))
Text(t("Hi, %@", model.me?.firstName ?: ""))       // Swift "\(name)" is %@
Text(t("%lld people in this house", house.memberCount))  // Swift "\(count)" (an Int) is %lld; plurals pick their form
Text(tPlural("Put the %lld items in the stock?", n, n))  // when the count isn't the first whole number
```

- `t()` answers in the app's language (Portuguese or English); a key missing from the table shows as
  itself, formatted (so English needs no table). Pass whole numbers as `Int`/`Long` (they pick the
  plural form). Text that iOS shows `verbatim:` stays a plain string.
- A string that isn't in the iOS catalog yet: add it there (with its pt-BR translation) and run
  `sync-strings.py`; commit both. No `strings.xml` for the app's text.
- Text only Android shows (where iOS says "iPhone", Android says "phone": `t("Same as the phone")`)
  goes in `android/scripts/android-strings.json` (`{key: {"pt-BR": ...}}`, plus `"en"` only when it
  differs from the key); `sync-strings.py` adds it after the catalogs, and refuses a key the catalogs
  already have.
- The language: `AppLanguage.chosen` (a StateFlow), `AppLanguage.choose(...)` (Settings), `AppLanguage.portuguese`.
  Changing it redraws the whole app at once. Numbers, money and dates: `Formats.money(12.9)` (iOS
  `money`), `Formats.amount(q, unit)` (iOS `amount`, "1 pc"), `Formats.number(x, grouping = false)`
  (the editors' numbers), `Formats.unitPrice(p)`, `Formats.dayMonth(date)`, `Formats.monthName(...)`,
  `Formats.abbreviatedDate(...)`, `Formats.abbreviatedDateTime(...)`, `Formats.longDateTime(...)`, or
  `Formats.date(value, "skeleton")`. Model labels: `ItemCategory.title`, `ItemUnit.title`, `Location.title`.

### Look: theme and components

- Colours (light and dark): `Theme.bg`, `card`, `text`, `muted`, `divider`, `field`, `accent`,
  `onAccent`, `mint`, `mintInk`, `sky`, `skyInk`, `warn`, `warnTint` (read in composables, exactly
  `ios/EasyLife/UI/Theme.swift`). A colour of your own that follows dark mode: `Dyn(0xLIGHT, 0xDARK).current()`.
- Type: `Type.display(size, weight = ExtraBold)` (Nunito; iOS `Type.display`, `.heavy` = ExtraBold) and
  `Type.text(size, weight = Normal)` (Inter), sizes as in iOS (in sp): `Text("…", style = Type.text(15, FontWeight.SemiBold), color = Theme.muted)`.
- Components (`shared/Components.kt`): `Card { }`, `PrimaryButton(text, onClick, enabled, busy)`,
  `SoftButton(text, onClick, icon = AppIcons.invite)`, `TextAction(text, onClick)` (a plain accent
  button), `Avatar(name, size, url)`, `AppTextField(value, onValueChange, placeholder)` (iOS
  `fieldStyle()`), `ErrorText(msg)`, `Pill(text, color, background)`, `LargeTitle`, `TopBar`,
  `SheetScaffold`, `BarButton`, `closeButton()`, `ConfirmDialog`, `EmptyState`, `NoHouse`,
  `ComingSoon`, `PersonRow(name, handle, avatarUrl)`, `StockRow(item, houseId, onList)`,
  `LogoMark(size)`, `Wordmark(size)`, `Modifier.pressable { }` (a tap that dims, no ripple, like iOS).
- Icons: `AppIcons.*` (line icons named after the SF Symbols iOS uses: `house`, `checklist`, `box`,
  `forkKnife`, `plus`, `camera`, `photo`, `qr`, `trash`, `edit`, `search`, `invite`, `cart`, `sparkles`,
  `chevron`, …), drawn with `Icon(AppIcons.plus, null, tint = Theme.accent)`. Need another? Make it in
  your module with `lineIcon("name", "M… svg path")`.
- Touch targets at least 44 dp. Design for a 360×640 dp phone first (iOS checks on the iPhone SE).

### Food icons

`FoodIcon.all`, `FoodIcon.named(name)`, `FoodIcon.suggestion(itemName)`, `icon.matches(query)`,
`icon.title`, `icon.image` (a drawable id), `ItemCategory.tint`, and
`ItemIconView(icon, category, houseId, size)` (a food icon, an emoji or the item's own photo on the
category's tile), all as in `ios/EasyLife/UI/FoodIcons.swift`. The pictures are `design/icons/*.svg`
rendered to PNGs by `android/scripts/sync-icons.sh` (macOS); to add an icon, draw it, run the script
(it also renders the logo and the launcher icon), and add it to `FoodIcons.kt` and iOS's `FoodIcons.swift`.

### Photos

- Showing the API's photos: `ApiImage(Photos.itemUrl(photoId, houseId))`,
  `ApiImage(Photos.recipeUrl(photoId, recipeId, thumb = true))`, `ApiImage(Photos.statusUrl(postId, thumb))`,
  `ApiImage(Photos.receiptUrl(draftId, houseId))`; `HousePhoto(houseId, photoId)` for an item's.
  Coil sends the session to the API (only), follows its redirect to the signed link, and caches by the
  API address in memory and on disk (emptied on sign-out). A just-uploaded picture:
  `Photos.put(context, url, bitmap)`. Avatars (`Avatar`) load their public URL with plain Coil.
- Getting a photo: `val pick = rememberPhotoPicker { uri -> }` (the system Photo Picker) and
  `val take = rememberTakePhoto { uri -> }` (the camera app); call `pick()` / `take()`. Neither needs a
  permission; both answer `null` when the person backs out.
- Making the JPEG the API wants (off the main thread, EXIF rotation applied):
  `PhotoJpeg.receipt(context, uri)` (iOS `receiptJPEG()`: 1600 px, 75 %; receipts, stock photos,
  statuses, recipe photos), `PhotoJpeg.square(context, uri, 512, 80)` (iOS `squareThumbnail(512)`: item
  photos; 85 for the profile photo), or `PhotoJpeg.load` + `fitted`/`squareThumbnail`/`jpeg` for more control.
- The receipt reader's QR scanner uses CameraX (`camera-camera2`, `camera-lifecycle`, `camera-view`) and
  ML Kit barcode scanning (bundled model) in `:feature:receipts`; the app declares the `CAMERA` permission
  (ask for it at runtime before scanning).

### Not on Android (yet)

- **Push notifications**: the API sends through APNs only; Android would need Firebase (FCM) keys.
  `AppModel.peopleOf`/`recipeRequest`/`tabRequest` are there for when it does.
- **On-device suggestions** (iOS's Foundation Models): no Android equivalent yet.

## Widgets, shortcuts and notifications

The Android side of AGENTS.md's "Newer iOS features", all in `:app`:

- **Widgets** (`widgets/Widgets.kt`, Jetpack Glance), 1:1 with `ios/EasyLifeWidgets`: the shopping list
  (small, medium, large), items about to expire (small, medium) and the month's spending, light and
  dark; a tap opens `easylife://open/list|stock|home`. They never call the API or hold the session: the
  app writes a snapshot (`widgets/WidgetSnapshot.kt`, `files/widget-snapshot.json`) whenever the open
  house's stock, list or spending change, and asks them to redraw (also every 6 hours and at the daily
  notice, for "Today" and "Tomorrow"). Signing out clears it. Their words come from `t()` (the widgets'
  catalog, `ios/EasyLifeWidgets/Localizable.xcstrings`, is read by `sync-strings.py` too); only the
  widget picker's names are in `res/values*/strings.xml` (the system reads them, in the phone's language).
  They use the system font (widgets can't use Nunito and Inter).
- **Launcher shortcuts** (`Shortcuts.kt`, the Siri phrases' counterpart): "Add to the list" (the list
  with the new item's editor: `easylife://open/list?add=1`), "Shopping list" and "Stock". They're
  dynamic shortcuts, published by the app, so their labels follow the app's language.
- **The shopping trip** (`notify/LiveShopping.kt`, iOS's Live Activity): an ongoing, silent notification
  (channel "shopping") from the first item put in the cart on this phone until the trip is finished or
  the list empties: what's left to buy, what's in the cart, the next items. A tap opens the list.
- **The daily expiring notice** (`notify/ExpiringWorker.kt`): Android has no push, so WorkManager runs
  a job every day from 9:00 local time that loads the open house's stock with the stored session and
  tells, once per item (and again if its date changes, like the server), what started expiring within
  the house's warning days, in the words of the push (`push.expiring.*`), on the channel "expiring". A
  tap opens the stock.
- The open house tells the app through `HouseStore.onChange` (`SystemSync.kt`); the shell
  (`SystemHooks`, called from `Root.kt`) asks once after sign-in to post notifications (Android 13+,
  like iOS asks for push), schedules the notice, and clears all of it on sign-out.

Try them on a phone or emulator: add a widget from the launcher; long-press the app icon for the
shortcuts; tick an item on the list for the trip's notification. The notice runs once a day from 9:00,
and WorkManager won't run it any earlier, even when forced: on an emulator, move the clock past its
next 9:00 (`adb shell settings put global auto_time 0`, then `adb shell cmd alarm set-time <ms>`) and
run it with `adb shell cmd jobscheduler run -f -n androidx.work.systemjobscheduler com.nelsul.easylife.debug <job id>`
(`adb shell dumpsys jobscheduler | grep ExpiringWorker` shows the id). It tells each item once a day:
to see it again, clear `shared_prefs/expiring-notice.xml` (with `run-as`) while the app is stopped.
`auto_time 1` puts the clock back.
