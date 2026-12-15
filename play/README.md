# Google Play kit – מה מבשלים

Everything needed to publish Ma Mevashlim on Google Play. Images are in this folder; the steps that only the account owner can do are in **Release steps** at the end.

| | |
|---|---|
| App ID | `com.yarongoldshtein.mamevashlim` (permanent) |
| Privacy policy | https://yarongoldshtein.github.io/ma-mevashlim/privacy.html |
| Category | Food & Drink |
| Price | Free, no ads, no in-app purchases |
| Upload key | Kept on your computer, outside the repo – back it up (GitHub secrets `UPLOAD_KEYSTORE_BASE64`, `UPLOAD_STORE_PASSWORD`) |

## Store listing (Hebrew, default language: עברית – he-IL)

**App name** (30 max): `מה מבשלים – תפריט לשבת`

**Short description** (80 max):
```
מגריל תפריט לליל שישי ולשבת מתוך המתכונים שלכם, לפי מזג האוויר וכללי הכשרות.
```

**Full description:**
```
מה מבשלים? בוחרים לאילו ארוחות צריך תפריט – ליל שישי, שבת בצהריים, מאפים לשבת – כמה מנות מכל סוג, והאפליקציה מגרילה תפריט מתוך המתכונים שלכם.

• מנות עיקריות, תוספות, סלטים, מרק, מנה לילדים, עוגות ומאפים לילדים
• כשרות: בשר וחלב לא נפגשים, ודגים לא עם בשר. ליל שישי של דגים ושבת בשרית – או כל סוג אחר, לבחירתכם
• מזג האוויר: כשקר או גשום מוצע מרק ומנות חורפיות, כשחם – מנות קיציות
• נעילת מנה, בחירה ידנית, החלפה, או הגרלה מחדש של כל התפריט
• שמירת תפריטים ושיתוף בוואטסאפ
• ספר מתכונים משלכם: מצרכים ואופן הכנה, קישור, תמונה, תגיות כמו טבעוני, צמחוני וללא גלוטן
• ייצוא וייבוא מתכונים כקובץ, כדי לשתף עם המשפחה
• כ-40 מתכונים לדוגמה כבר בפנים
• בעברית, בלי פרסומות ובלי חשבון
```

**Graphics**
- App icon: `icon-512.png` (512 × 512)
- Feature graphic: `feature-graphic.png` (1024 × 500)
- Phone screenshots: `screenshots/01…06` (1080 × 1920)

## App content forms

**Data safety** (please read before submitting: the answers are your declaration)
- Does the app collect or share user data? **Yes**, only this:
  - **Location → Approximate location:** *Collected* yes (it leaves the phone: rounded to about 10 km, sent to Open-Meteo for the forecast). *Shared*: no (Open-Meteo only processes the request to return the forecast). *Processed ephemerally*: yes. *Required*: no, optional. *Purpose*: App functionality.
  - Data is **encrypted in transit** (HTTPS).
  - Users can't request deletion because nothing is stored off the phone; say so where asked.
- Photos, recipes and menus stay on the phone and are only sent where the user chooses (export or share), so they are **not** collected.

**Content rating (IARC questionnaire)**
- Category: *Utility, productivity, communication or other*. Answer **No** to every question. Users can share a menu or a recipe file through other apps, but there is no communication between users inside the app. Expected rating: everyone (3+).

**Target audience:** 18 and over. The app mentions kids' dishes but is for the parents who cook; choosing 18+ avoids the Families policy.

**Other declarations**
- Ads: **No ads.**
- App access: **All functionality is available without special access.**
- Permissions: `INTERNET` (weather forecast), `ACCESS_COARSE_LOCATION` (optional, foreground only). No background-location declaration is needed.

## Release steps (account owner)

1. **Create a developer account** at https://play.google.com/console (one-time $25, identity verification), if not done yet.
2. **Create the app:** name `מה מבשלים`, default language Hebrew, *App*, *Free*. Accept the declarations.
3. **Build the bundle:** on GitHub, *Actions → Release (Google Play) → Run workflow*. Download the `ma-mevashlim-release` artifact; upload `app-release.aab`. Upload `mapping.txt` under *App bundle explorer → Downloads → ReTrace mapping file*.
4. **Play App Signing:** accept the default (Google creates and keeps the app-signing key).
5. **Fill in** *Store listing*, *Privacy policy*, *App content* (the forms above).
6. **Closed test:** at least **12 testers for 14 days** (required for new personal accounts), then **apply for production**.

Each upload needs a higher version code. It's the number of commits, so commit, push, and run the Release workflow again for every new upload.

Installing from Google Play replaces your sideloaded copy only after you uninstall it once. **Export your recipes first** (המתכונים שלי → ייצוא כל המתכונים) and import them into the Play version.
