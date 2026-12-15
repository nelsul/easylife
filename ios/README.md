# iOS: EasyLife

One SwiftUI app, **iOS 16 and later**, with newer features (Liquid Glass on iOS 26+) behind `if #available`. It talks to the EasyLife API ([api/API.md](../api/API.md)) and logs in at the account service.

| Folder | What |
|---|---|
| `EasyLifeKit/` | Swift package with everything that isn't UI: the API's shapes, the HTTP clients (EasyLife and the account service), the session in the Keychain. `swift test`, no simulator |
| `EasyLife/App/` | The entry point and `AppModel` (the person, their houses, the open house) |
| `EasyLife/UI/` | `Theme` (colours for light and dark, Nunito and Inter) and shared components (logo, cards, buttons) |
| `EasyLife/App/` | Also `HouseStore`: the open house's places, stock and list, kept live by the house's events |
| `EasyLife/Features/` | The screens: sign-in, home, houses and joining, stock (with the item editor and the icon picker), the shopping list, and the tab bar |
| `scripts/sync-icons.sh` | Copies `design/icons/*.svg` into the asset catalog as `icon-<name>` |
| `EasyLife/Resources/` | Fonts (Nunito and Inter, SIL OFL, with their licences), the asset catalog (app icon, logo, colours) and `Localizable.xcstrings` (English source, pt-BR translations) |
| `project.yml` | The Xcode project, for XcodeGen. The `.xcodeproj` is generated and not in git |
| `Config/` | On the simulator, `Debug` points at the local stack; on a real iPhone, at production. `Local.xcconfig` (git-ignored) holds `DEVELOPMENT_TEAM` |

## Build and run

```bash
brew install xcodegen          # once
cd ios && xcodegen generate    # after pulling or changing project.yml
(cd EasyLifeKit && swift test)
```

Then build the `EasyLife` scheme for an iOS simulator. With the local stack running (root [AGENTS.md](../AGENTS.md)), `-devToken tok-ana` signs in as a test person in Debug, and `-AppleLanguages "(pt-BR)"` shows the app in Portuguese:

```bash
xcrun simctl launch --terminate-running-process <udid> com.nelsul.easylife -devToken tok-ana -AppleLanguages "(pt-BR)"
```

Check layouts on the 4.7" iPhone SE simulator first (375×667 pt), in light and dark.

## Things that matter

- **iOS 16 is the floor.** State is `ObservableObject` (no `@Observable`), no `#Preview`, no SwiftData; anything newer goes behind `if #available`. The compiler enforces the floor.
- **Text people read** goes through `Localizable.xcstrings`: English keys, with a pt-BR translation for each. Write code and keys in English.
- **Colours** for light and dark come from `Color(light:dark:)`, which is `nonisolated`: SwiftUI resolves it off the main thread, and a main-actor provider crashes there.
- **The floating tab bar** covers the bottom of each screen: every scrolling screen adds `.tabBarClearance()` to its own scroll view.
- **Live changes**: `HouseStore` listens to `houseEvents` while the app is in front and reloads the part that changed; after a reconnect it reloads everything.
- **Links**: the app opens `easylife://join/<code>` (`CFBundleURLTypes` in `project.yml`), which the house link's page on easylife.nelsul.com sends it to. A link opened while signed out waits for the sign-in (`AppModel.joinCode`). On the simulator: `xcrun simctl openurl <udid> easylife://join/<code>`.
- **The session token** lives only in the Keychain (`TokenStore`, this device only). Never log it.
- **No warnings**: a build shows none outside third-party packages. Fix a warning, don't silence it.
- **Fonts** are registered from `Info.plist` (`UIAppFonts`) and sized with Dynamic Type through `Type.display` (Nunito) and `Type.text` (Inter).
