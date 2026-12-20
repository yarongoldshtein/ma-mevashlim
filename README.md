# Ma Mevashlim (מה מבשלים?)

An Android app that draws what to cook for Friday-night dinner and Shabbat lunch from your own recipes. The app is in Hebrew (right-to-left).

## Features

- **Start: occasions** – choose which occasions need a menu: ליל שישי, שבת בצהריים and/or מאפים לשבת (a cake and something baked or fried for the kids). If a menu is in progress, "חזרה לתפריט הנוכחי" goes straight back to it.
- **Quantities** – how many mains, sides, salads, kids' dishes and soups (or soup by the weather) each meal gets, and how many cakes and kids' bakes; optionally "רק מנות:" a diet tag such as ללא גלוטן for the whole menu. The numbers are remembered.
- **The menu** – per dish: lock / unlock it, choose a dish yourself (it's locked automatically), or swap it. Redraw one occasion or "הגרלה מחדש לכל התפריט"; locked dishes always stay. Change the quantities later without losing locked dishes. Share the menu as text (WhatsApp, email…).
- **Saved menus** – "שמירה" saves the menu under a name (default "תפריט" + date and time; a name that already exists gets "(1)", "(2)"…) and releases every lock. "תפריטים קודמים" lists them: view, share, delete, or use one again.
- **Drawing rules**
  - Each meal's main dishes are of one type, set in Settings: fish on ליל שישי and meat on שבת בצהריים by default (also dairy, vegetarian, or any).
  - Meat and dairy never meet in one meal, and fish never meets meat. Hand-picked dishes can't clash with a locked dish; unlocked dishes that clash are redrawn.
  - No dish twice in an occasion; the rest of the weekend and dishes from menus saved in the last two weeks are avoided when possible.
  - If a course has no suitable dish, the menu says what's missing.
- **Weather** – with the approximate-location permission, the weekend forecast (Open-Meteo) decides:
  - cold (≤18° or rain) suggests soup and allows winter (חורפי) dishes, not summer (קיצי) ones;
  - hot (≥25°) allows summer dishes, not winter ones;
  - in between, or without location/internet, all dishes are allowed and soup is your choice.
  Off-season dishes are used only when nothing else fits, marked "(לא עונתי)". Thresholds are adjustable in Settings.
- **My recipes** – search, filter by tag, add, edit and delete. Each dish has a title, built-in tags (meal, course, kids' bakes, kid-friendly, fish, season), your own tags, kashrut (בשרי/חלבי/פרווה), free text for ingredients and preparation, a link that opens in the browser (or fills in the recipe from the page: name, ingredients, steps and picture, with suggested tags and kashrut to check), and a picture from the gallery or camera.
- **Tags** – טבעוני, צמחוני and ללא גלוטן come built in; add, rename or delete tags in Settings (renaming and deleting update every recipe).
- **Export and import** – export all recipes or a selection (long-press) to one file, including pictures. Share it or save it to a folder; open it on another phone with "Open with" or the app's import. A preview lets you choose what to add; identical dishes are skipped and name clashes renamed.
- **39 sample recipes** – kosher Shabbat classics with ingredients and short steps written in our own words, tagged טבעוני / צמחוני / ללא גלוטן where the ingredients clearly allow it.

## Privacy

- Only two things leave the phone: the approximate location, rounded to about 10 km, sent to [Open-Meteo](https://open-meteo.com) for the forecast; and, only when you tap "שאיבת המתכון מהקישור", a request for that recipe page and its picture to the site in the link, as a browser would.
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
