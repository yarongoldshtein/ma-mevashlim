# Ma Mevashlim (מה מבשלים?)

An Android app that draws what to cook for Friday-night dinner and Shabbat lunch from your own recipes. The app is in Hebrew (right-to-left).

## Features

- **This week's menu** – a drawn menu for ליל שישי and צהרי שבת, plus a separate מאפים לשבת section with a cake and a baked or fried kids' treat (פינוק לילדים). Redraw a whole section or swap a single dish, and turn soup and a kids' dish (meals) or cake and the treat (baking) on or off. Share the menu as text (WhatsApp, email…).
- **Drawing rules**
  - Each meal gets the courses set in Settings (default: 1 main, 2 sides, 2 salads).
  - Meat and dairy never meet in one meal, and fish never meets meat.
  - No dish twice in a meal; the weekend and the last two weeks are avoided when possible.
  - If a course has no suitable dish, the menu says what's missing.
- **Weather** – with the approximate-location permission, the weekend forecast (Open-Meteo) decides:
  - cold (≤18° or rain) suggests soup and allows winter (חורפי) dishes, not summer (קיצי) ones;
  - hot (≥25°) allows summer dishes, not winter ones;
  - in between, or without location/internet, all dishes are allowed and soup is your choice.
  Off-season dishes are used only when nothing else fits, marked "(לא עונתי)". Thresholds are adjustable in Settings.
- **My recipes** – search, filter by tag, add, edit and delete. Each dish has a title, built-in tags (meal, course, kids' treat, kid-friendly, fish, season), your own tags, kashrut (בשרי/חלבי/פרווה), free text for ingredients and preparation, a link that opens in the browser, and a picture from the gallery or camera.
- **Export and import** – export all recipes or a selection (long-press) to one file, including pictures. Share it or save it to a folder; open it on another phone with "Open with" or the app's import. A preview lets you choose what to add; identical dishes are skipped and name clashes renamed.
- **39 sample recipes** – well-rated kosher recipes (mostly 10 דקות and Foody, one Niki B), each with a link to the original, the ingredients, and short steps written in our own words.

## Privacy

- The only data that leaves the phone is the approximate location, rounded to about 10 km, sent to [Open-Meteo](https://open-meteo.com) for the forecast.
- Recipes and pictures are stored only in the app's private storage. **Uninstalling the app deletes them** – export first to keep a backup.
- Imported files are checked before anything is saved: size (20 MB max), format, text lengths and links (http/https only). Pictures are decoded and re-saved by the app.

## Build

Requirements: Android Studio (or the Android SDK with platform 36) and JDK 17+.

```bash
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Every push to `main` runs the unit tests and builds the APK in GitHub Actions; download `ma-mevashlim-debug-apk` from the run's **Artifacts**.

### Signing

GitHub builds are signed with one permanent key, so each new APK installs as an update over the previous one. The key and its password are stored in the repository secrets `SIGNING_KEYSTORE_BASE64` and `SIGNING_STORE_PASSWORD`.

To build a signed APK locally:

```bash
SIGNING_KEYSTORE=/path/to/key.jks \
SIGNING_STORE_PASSWORD="$(cat /path/to/password.txt)" \
./gradlew assembleDebug
```

Without these variables the build uses a temporary debug key, and Android won't install that APK over one signed with the permanent key.
