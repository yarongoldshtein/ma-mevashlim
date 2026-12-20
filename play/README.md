# Google Play kit – מה מבשלים

Everything needed to publish Ma Mevashlim on Google Play. Images are in this folder; the steps that only the account owner can do are in **Release steps** at the end.

| | |
|---|---|
| App ID | `com.yarongoldshtein.mamevashlim` (permanent) |
| Privacy policy | https://yarongoldshtein.github.io/ma-mevashlim/privacy.html |
| Feedback form | https://forms.gle/ruwAQeuG2vCftuXN8 (also in the app's Settings) |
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

### Data safety

Play Console → *App content → Data safety*. The first screen, *Data collection and security*:
1. "Does your app collect or share any of the required user data types?" → **Yes**
2. "Is all of the user data collected by your app encrypted in transit?" → **Yes**
3. "Which of the following methods of account creation does your app support?" → **My app does not allow users to create an account**
4. "Do you provide a way for users to request that their data is deleted?" → **No** (nothing is stored off the phone; uninstalling the app deletes everything)
5. *Data types* → tick only **Location → Approximate location** (rounded to about 10 km and sent to Open-Meteo for the weather forecast).
6. *Data usage and handling → Approximate location*:
   - Is this data collected, shared, or both? → **Collected** (not shared)
   - Is this data processed ephemerally? → **Yes**
   - Is this data required for your app, or can users choose whether it's collected? → **Users can choose whether this data is collected**
   - Why is this user data collected? → **App functionality**
7. *Next → Save*. Photos, recipes and menus aren't declared: they stay on the phone, and are sent only where the user chooses to export or share them.

### Content rating

*App content → Content rating → Start questionnaire*:
1. Category: *Utility, productivity, communication or other*. Sharing a menu or recipe file through other apps isn't user interaction inside the app.
2. Answer **No** to every question (violence, sexual content, language, controlled substances, gambling, user interaction, sharing location with other users, digital purchases).
3. *Save → Submit*. Expected rating: everyone (3+).

### Target audience and content

*App content → Target audience and content* → age groups: tick only **18 and over**. When asked whether the app could unintentionally appeal to children → **No**.

### Permissions in this app

`INTERNET` (weather forecast, and fetching a recipe page from a link you enter), `ACCESS_COARSE_LOCATION` (optional, while using the app).

## Common questions in Play Console

| Play Console asks | Answer |
|---|---|
| Advertising ID: does your app use advertising ID? | **No** |
| Health apps | **My app does not have any health features** |
| Financial features | **My app doesn't provide any financial features** |
| Government apps | **No** |
| News apps | **No** |
| Ads: does your app contain ads? | **No, my app does not contain ads** |
| App access | **All functionality in my app is available without any access restrictions** |
| Location permissions | Foreground only (while using the app): no background-location form |
| Photo and video permissions | Nothing to declare: the app uses the system photo picker, which needs no permission |
| Foreground service | Nothing to declare: the app doesn't use one |
| "Target API level" warning | Nothing to do: the app targets the latest Android (API 36) |

If Play Console adds a question that isn't here: the app has **no ads, no account, no payments, no health or finance features**, and the only data that leaves the phone is what is declared in Data safety above.

## Release steps (account owner)

1. **Create a developer account** at https://play.google.com/console (one-time $25, identity verification), if not done yet.
2. **Create the app:** name `מה מבשלים`, default language Hebrew, *App*, *Free*. Accept the declarations.
3. **Build the bundle:** on GitHub, *Actions → Release (Google Play) → Run workflow*. Download the `ma-mevashlim-release` artifact; upload `app-release.aab`. Upload `mapping.txt` under *App bundle explorer → Downloads → ReTrace mapping file*.
4. **Play App Signing:** accept the default (Google creates and keeps the app-signing key).
5. **Fill in** *Store listing*, *Privacy policy*, *App content* (the forms above).
6. **Closed test:** at least **12 testers for 14 days** (required for new personal accounts), then **apply for production**.

Each upload needs a higher version code. It's the number of commits, so commit, push, and run the Release workflow again for every new upload.

Installing from Google Play replaces your sideloaded copy only after you uninstall it once. **Export your recipes first** (המתכונים שלי → ייצוא כל המתכונים) and import them into the Play version.
