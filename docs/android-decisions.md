# Android app: decisions to review

The Android app was built while Nelson was away, with the instruction to decide and write down every choice. Each item says what was chosen, the alternatives, and what changing it would take. Nothing here is hard to undo unless it says so.

## Platform

1. **Android 11 and up (minSdk 30)**, the same floor as Albums Lite. Newer features (per-app language in system settings, themed icons) are used where the phone has them.
   - Alternatives: Android 8 (minSdk 26) reaches a few more old phones; Android 16 only (like the full Albums) would drop most phones.
2. **Package `com.nelsul.easylife`**, the same id as the iOS bundle; debug builds are `com.nelsul.easylife.debug`, so both can be installed side by side.

## Release and distribution

3. **The release APK is signed with this Mac's debug key**, the same fallback Albums uses: no real Android key exists yet for any nelsul.com app. It installs and runs like any release build (minified, points to production).
   - **Your decision:** create a real upload key for EasyLife (needed for Google Play, and so updates install over the old app). Once it exists, phones with the debug-signed APK must uninstall it once. Recipe in `android/README.md` ("Release key").
4. **Distribution is the APK file only** for now. Google Play (internal testing, like TestFlight's "Amigos") needs a Play developer account and the real key.
5. **No Android job in CI.** Adding one means editing `.github/workflows/`, and a merge that touches the workflows redeploys the API. The Android build is checked locally (`./gradlew :core:testDebugUnitTest :app:assembleDebug`).
   - Alternative: add an `android` job to `ci.yml` (one redeploy of the same API when it merges).

## Features that work differently from iOS

6. **No push notifications on Android yet.** The API sends pushes only through APNs; Android needs Firebase Cloud Messaging: a Firebase project (your Google account), its key in the `production` environment, and a new adapter in the API.
   - Chosen meanwhile: a daily local notice for items about to expire, computed on the phone from the open house's stock (WorkManager, from 9:00), with the same words as the push, so the most useful push still arrives. Invites, requests to join, approvals, recipe and status notices don't arrive on Android until FCM exists.
   - The notice covers **the open house only** (the server's push covers every house the person is in). Alternative: one notice per house.
   - **Your decision:** set up FCM (I can do the API and app side once the Firebase project exists).
7. **Language applies at once.** On iOS the app has to be opened again; on Android the screen changes immediately. Pushes and widgets follow the chosen language.
8. **Widgets** (Glance): shopping list, items about to expire and the month's spending, like iOS. They use the system font in bold, because Glance widgets can't use Nunito and Inter. They redraw every 6 hours and at 9:00, so "Today"/"Tomorrow" stay right (iOS redraws at midnight). No preview picture in the widget picker yet.
9. **Siri and Shortcuts → app shortcuts.** Long-pressing the icon offers "Add to the list", "Shopping list" and "Stock". They are created by the app (dynamic), so they follow the language chosen in the app, but appear only after the app's first launch. Google Assistant voice phrases (App Actions) are not set up.
10. **Live Activity → an ongoing, silent notification** while someone is shopping (from the first item in the cart until the trip ends or the list empties), with the items left and the next three. Android 13+ asks for permission to show notifications once, after sign-in (iOS asks for push at the same moment).
11. **On-device intelligence (Apple Foundation Models) is not ported.** Android's equivalent (Gemini Nano through ML Kit) runs on few phones; the icon match by words works the same as iOS without it.
12. **NFC-e QR scanning uses ML Kit's bundled barcode model** with a live CameraX preview: works offline and without Google Play services. It needs the camera permission; when it's refused, the screen says why and offers the settings or pasting the QR code's link.
   - It is most of the release APK's size (about 25 MB, native code for four processor types). Google Play would shrink it per phone (App Bundle); for the APK, one file per processor type is the alternative.
   - Alternative: Google's code scanner (smaller APK, no camera permission, needs Play services).

## Shared with iOS

13. **The words come from the iOS String Catalog.** `android/scripts/sync-strings.py` turns `Localizable.xcstrings` into the app's translations, so a text changed on iOS changes on Android with one command. No `strings.xml` for screen text.
14. **The food icons are the same SVGs** (`design/icons/`), rendered to PNGs by `android/scripts/sync-icons.sh`.
15. **Android-only words** (where iOS says "iPhone" Android says "phone"; the camera permission texts) live in `android/scripts/android-strings.json`, with their pt-BR, so the iOS catalog only has what iOS shows.

## Look and behaviour

16. **Same screens and words as iOS**, drawn with Compose. Where Android has no matching control, the closest one: dropdown menus for iOS pickers and context menus, Material date and time dialogs, dialogs for iOS action sheets ("Finish shopping" asks with three stacked choices), swipe rows built for the app (short swipe shows the buttons, long swipe runs the first). Half-height iOS sheets open full screen.
17. **Portrait only**, like iOS.
18. **Launcher icon**: the bag with the check on mint, as an adaptive icon. No themed (monochrome) version: the white check would disappear. Alternative: draw a monochrome layer by hand.

## Found on the way

19. **Fixed in both apps:** "Remove photo" was translated "Tirar foto" (the same as "Take a photo") in the iOS catalog; it's now "Remover foto".
20. **Different from iOS on purpose:** clearing the recipe search shows all recipes again (on iOS the last results stay until a reload, which looks like an iOS bug worth fixing there too).
21. **Not added:** the brief for the people screen mentioned removing members, leaving and deleting a house, which iOS doesn't have either (the API may; the apps don't). **Your decision:** whether both apps should get them.

## Not checked yet

- **On a real phone and against production**: everything was checked on the emulator (Android 17, a 6.4" screen and the 360×640 dp small screen, light and dark, English and Portuguese, font scale 1.3) against the local stack, with the iOS simulator open beside it for the live list.
- **Scanning a real NFC-e QR code**: the emulator's camera can't see one; the permission flow and pasting the link were checked.
- **Widgets on other launchers** than the emulator's.
