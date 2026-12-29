# كاش سريع (Cash Quick) — Design Specification

- **Date:** 2026-12-29
- **Platform:** Android (Native Kotlin + XML Views, 100% Offline)
- **Package ID:** `com.cashquick.ussd`
- **Default App Name:** `كاش سريع` *(configurable in `res/values/strings.xml`)*
- **SDK Targets:** `minSdk = 23` (Android 6.0), `targetSdk = 35` (Android 15), `compileSdk = 35`

---

## 1. Goal & Principles

Build an ultra-lightweight, 100% offline Android utility that generates and dials Vodafone Cash transfer USSD codes in the format `*9*7*<number>*<amount>#` (plus one-tap balance inquiry `*9*13#`), designed to launch instantaneously on low-end and modern Android devices alike.

**Non-negotiable constraints:**
1. **100% Offline:** Zero network calls and zero `android.permission.INTERNET` permission in `AndroidManifest.xml`.
2. **Zero Sensitive Permissions:** No `CALL_PHONE` (uses `Intent.ACTION_DIAL`) and no `READ_CONTACTS` (uses system contact picker `Intent.ACTION_PICK` with temporary per-URI read grant).
3. **Ultra-Lightweight:** Pure Kotlin + XML Views + built-in `org.json` + `SharedPreferences` (no Compose, no Flutter/WebView, no Room, no Gson/Moshi, no Material/RecyclerView bloat). Target minified APK size `< 2.5 MB`.
4. **Privacy:** `android:allowBackup="false"` so saved transfer numbers and recent amounts are never uploaded to cloud backups.

---

## 2. User Experience & Entry Points

### 2.1 Main Screen (`MainActivity`) & Visual Design Direction
Single Arabic RTL screen (`android:supportsRtl="true"`) designed for **maximum simplicity, elegance, visual calm, and generous rounded corners** with automatic system light/dark theme (`DayNight`).

#### Visual & Tactile Styling Tokens
- **Simplicity & Hierarchy:** Airy spacing (`16dp` outer padding, `12dp–16dp` vertical rhythm), zero visual clutter, soft flat elevation using hairline strokes instead of heavy drop shadows.
- **Harmonious Rounded Corners (every interactive surface uses matched ripple masks so touch ripples stay strictly rounded):**
  - Main input card, favorite/recent containers, dialogs, and Home Screen Widget container: **`24dp`** radius.
  - Phone/Amount input boxes, USSD code preview container, primary & secondary buttons: **`16dp`** radius.
  - Quick amount buttons (`100` / `200` / `500` / `1000`), carrier badge, last-amount pill, inline Paste/Contacts pills, and Widget favorite chips: **full pill (`999dp`)**.
- **Color Palette (Light / Dark):**
  - Light: soft canvas `#F6F6F7`, crisp card `#FFFFFF` with `1dp` hairline `#EBECEF`, signature red primary `#E60000` (pressed `#C40000`), soft red highlight `#FFF0F0`, primary text `#18181B`, secondary text `#6B7280`.
  - Dark: deep canvas `#0F0F12`, elevated card `#1A1A1F` with `1dp` hairline `#2A2A32`, crisp red accent `#FF3B3B` (pressed `#E02828`), subtle red tint `#2D1416`, primary text `#F4F4F6`, secondary text `#9CA3AF`.
- **Typography:** Clean Arabic UI labels with generous line height, paired with crisp LTR numerals (`fontFeatureSettings="tnum"`) for phone numbers, amounts, and the live `*9*7*...#` preview.

**Critical RTL/LTR Rule:** The overall layout is RTL (Arabic), while the **phone input**, **formatted phone review badge**, **amount input**, and **live USSD code preview** explicitly enforce `android:textDirection="ltr"` so `*9*7*...#` and numbers never visually invert.

#### Top Bar
- App title (`كاش سريع`) on the start side.
- Compact **"الرصيد"** (`*9*13#`) button on the end side that opens the dialer with `tel:*9*13%23` (or copies `*9*13#` if no dialer exists).

#### Primary Input Card
1. **Phone Number Field:**
   - Accepts Arabic-Indic (`٠`–`٩`), Persian (`۰`–`۹`), and Western (`0`–`9`) digits as well as pasted formatted strings.
   - Does **not** set restrictive `android:digits="0123456789"` in XML (which would silently reject Arabic keyboard input); instead uses a custom `InputFilter` (converts `٠-٩`/`۰-۹` → `0-9` immediately on every keystroke) + recursion-guarded `TextWatcher`:
     - **Single-character manual typing:** converts Arabic/Persian digits to `0-9` live without mutating partial prefixes mid-stroke; automatically collapses to canonical 11-digit `01...` once a complete prefixed form (`+201...`, `00201...`, `201...`) is entered.
     - **Multi-character paste directly into field (or Paste button / Share / Contact Pick):** runs `extractFromText()` / `normalizeDirect()` immediately to convert strings such as `"+20 10 60575945"` or full WhatsApp messages into `"01060575945"` while placing the cursor cleanly at the end.
   - Inline action buttons:
     - **Paste (`لصق`):** Reads clipboard, extracts and normalizes the first Egyptian mobile number even from full messages (e.g., `"حول لي 500 على +20 10 60575945"` → `"01060575945"`). Shows a friendly toast if the clipboard is empty or contains no Egyptian mobile number.
     - **Contacts (`جهات الاتصال`):** Launches `Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)` inside `try/catch (ActivityNotFoundException)`. Queries `Phone.NUMBER` and `Phone.DISPLAY_NAME`, normalizes the number, and associates the contact's name automatically with the current entry (used in Recents and pre-filled when starring as Favorite).
     - **Clear (`×`):** Visible whenever the field is non-empty; clears number and attached contact name.
     - **Star (`☆` / `★`):** Enabled when the phone number is valid; adds/removes from Favorites (adding opens a compact dialog pre-filled with the contact name if known, or blank for an optional short label).
   - **Smart Recognition & Visual Grouping Row (under phone field):**
     - When valid: displays formatted visual review **`010 6057 5945`** (`3-4-4` grouping, LTR) + carrier chip:
       - `010` → **فودافون** (red accent badge)
       - `011` → **إي آند (اتصالات)** + subtle note: *«محفظة شبكة أخرى»*
       - `012` → **أورانج** + subtle note: *«محفظة شبكة أخرى»*
       - `015` → **وي (WE)** + subtle note: *«محفظة شبكة أخرى»*
     - When incomplete (`1`–`10` digits with valid prefix so far): shows calm counter (`7 / 11 رقم`).
     - When invalid prefix or too long: shows clear red validation hint (e.g. *«رقم مصري غير صحيح (يجب أن يبدأ بـ 010 أو 011 أو 012 أو 015)»*).

2. **Amount Field (EGP):**
   - Numeric keyboard (`inputType="number"`), live conversion of `٠`–`٩` and `۰`–`۹` to `0`–`9`, integer digits only (no decimals/dots), strips leading zeros (`050` → `50`), max 7 digits (`1` to `9999999`).
   - **No `< 5 EGP` warning:** Any positive integer `>= 1` is accepted silently without nagging.
   - **Quick Amount Buttons:** 4 compact buttons: **`100`**, **`200`**, **`500`**, **`1000`**. Tapping a button **replaces** the amount field (never adds/accumulates) to prevent accidental doubling, and highlights the matching button.

3. **Live Code Preview Bar (`LTR`):**
   - Always visible above primary actions, displaying `*9*7*01060575945*100#` when valid, or a dimmed placeholder pattern `*9*7*-----------*---#` with filled parts updated live as the user types.

4. **Primary Actions:**
   - **«تحويل الآن» (Primary full-width button):** Enabled/validated on tap. If inputs are invalid, focuses the offending field and shows inline error. If valid: saves/updates the contact in Recents (recording `lastAmount` and `displayName`), updates shortcuts/widgets if needed, and launches `Intent(Intent.ACTION_DIAL, Uri.parse("tel:*9*7*<number>*<amount>%23"))`. Catches `ActivityNotFoundException` and falls back to copying the code to clipboard with a clear message.
   - **«نسخ الكود» (Secondary button):** Validates inputs, copies `*9*7*<number>*<amount>#` to clipboard, and shows confirmation toast.

#### Bottom Sections (Same Scrollable Screen)
1. **المفضلة (Favorites — max 20, preserved in insertion order so Home Screen Widget slots stay stable):**
   - Displayed as a clean list/grid of cards showing label (or formatted number), carrier badge, and overflow/long-press options (Rename / Delete).
   - **Tap behavior:** Fills the **phone number only**, attaches its saved label, clears any stale amount error, moves focus to the **Amount** field, and opens the numeric keyboard.
2. **الأخيرة (Recents — max 10, deduplicated by normalized number, newest first):**
   - Each row displays label (if known from Contacts or Favorites), formatted number (`010 6057 5945`), carrier badge, a star icon (promote to Favorites), and — if `lastAmount` exists — a **separate small pill button** (e.g. `200 ج`).
   - **Safety rule on tap:** Tapping the row fills the **phone number only** and focuses the Amount field. Tapping the separate **`200 ج` pill** explicitly fills both the number and that previous amount.
   - Includes a **"مسح الكل"** action with a confirmation dialog.

---

### 2.2 Home Screen Widget (`QuickTransferWidgetProvider`)
- **Default Size:** `4×1` (`minWidth = 250dp`, `minHeight = 56dp`), resizable both horizontally and vertically (`minResizeWidth = 180dp`, `minResizeHeight = 56dp`).
- **Compact Mode (`4×1`, height `< 100dp`):**
  - One primary compact button **«تحويل جديد»** + up to **3** top Favorites chips (showing short label, or last 4 digits like `..5945` when unlabeled).
- **Expanded Mode (`4×2+`, height `>= 100dp`, handled via `onAppWidgetOptionsChanged`):**
  - Header bar with app name + **«تحويل جديد»** button, followed by up to **6** top Favorites in a 2×3 grid.
- **Empty Favorites State:** Shows **«تحويل جديد»** plus a subtle prompt button («أضف أرقامك المفضلة من التطبيق»).
- **Tap Behavior:**
  - Favorite chip → opens `MainActivity` with `EXTRA_PREFILL_NUMBER` (and `EXTRA_PREFILL_LABEL`); app fills number immediately and focuses Amount field with keyboard open.
  - «تحويل جديد» → opens `MainActivity` with `EXTRA_FOCUS_PHONE`.
- **Auto-Refresh:** `QuickTransferWidgetProvider.refreshAll(context)` is invoked whenever Favorites are added, renamed, or removed. All `PendingIntent`s use `FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE` with distinct request codes per slot.

---

### 2.3 Additional Fast-Access Entry Points
1. **Share to App (`Intent.ACTION_SEND`, `text/plain`):**
   - Declared in `AndroidManifest.xml` on `MainActivity` with label `تحويل كاش سريع`.
   - Extracts the first Egyptian mobile number from shared WhatsApp/SMS text using `EgyptianPhoneParser.extractFromText()`.
   - If found: fills the phone field and focuses Amount. If not found: opens app normally and displays a brief toast (*«لم يتم العثور على رقم مصري في النص المشارك»*).
2. **App Shortcuts (`AppShortcutManager`):**
   - Uses `ShortcutManagerCompat` (`androidx.core:core-ktx`, gracefully no-ops below API 25).
   - 1 static shortcut (**«تحويل جديد»**) + up to **3 dynamic shortcuts** synced automatically from top Favorites whenever Favorites change.
3. **Quick Settings Tile (`QuickTransferTileService`):**
   - `@RequiresApi(Build.VERSION_CODES.N)` service declared with `BIND_QUICK_SETTINGS_TILE` permission and `TILE_LABEL` (`كاش سريع`).
   - One tap from the Android notification shade launches `MainActivity` cleanly (uses `startActivityAndCollapse(PendingIntent)` on API 34+ and `startActivityAndCollapse(Intent)` on API 24–33).

---

## 3. Architecture & Module Boundaries

The codebase is split into small, single-responsibility units separating pure Kotlin domain logic (0 Android imports, fast JVM unit tests) from thin Android UI/system adapters:

```text
app/src/main/java/com/cashquick/ussd/
├── domain/
│   ├── DigitNormalizer.kt        # Arabic/Persian -> ASCII digits + bidi/invisible char stripping
│   ├── EgyptianPhoneParser.kt    # Direct normalization, WhatsApp/text extraction, carrier & format
│   ├── UssdCodeBuilder.kt        # Amount validation, *9*7*num*amt#, *9*13#, %23-only tel: URI
│   ├── ContactModels.kt          # SavedContact data class & immutable state snapshot
│   └── ContactsStateReducer.kt   # Pure list operations (dedup, max 20 favs / 10 recents, JSON ser/deser)
├── data/
│   └── ContactsStore.kt          # Thin SharedPreferences wrapper backed by ContactsStateReducer
├── ui/
│   ├── MainActivity.kt           # Single-screen UI controller, contact picker, intents, clipboard, dialer
│   └── DigitInputFilters.kt      # InputFilters converting Arabic/Persian digits live without blocking IME
└── integration/
    ├── QuickTransferWidgetProvider.kt  # 4x1 & 4x2 adaptive AppWidgetProvider
    ├── AppShortcutManager.kt           # Dynamic launcher shortcuts synced with Favorites
    └── QuickTransferTileService.kt     # API 24+ Quick Settings Tile
```

### Key Unit Contracts

1. **`DigitNormalizer`**:
   - `toAsciiDigits(input: String): String` — converts `٠-٩` and `۰-۹` to `0-9`, strips bidi/zero-width/NBSP control characters.
   - `digitsOnly(input: String): String` — `toAsciiDigits` then keeps only `'0'..'9'`.

2. **`EgyptianPhoneParser`**:
   - `normalizeDirect(raw: String): String` — normalizes phone-like strings (`+20 10 60575945`, `0020 10...`, `+20010...`, `2010...`, `20010...`, `1060575945`, `010-6057-5945`, Arabic numerals) into canonical digits (`01060575945` when matching Egyptian patterns).
   - `extractFromText(text: String): String?` — finds the first Egyptian mobile number inside free-form prose/messages (e.g., `"ابعتلي 500 على +20 10 60575945"`) without concatenating unrelated numbers like `500`, and returns its canonical 11-digit string (or `null` if none found).
   - `parse(raw: String): PhoneParseResult` — returns `Empty`, `Valid(normalized, formatted, carrier)`, `Incomplete(digits, carrierHint)`, `InvalidPrefix(digits)`, or `InvalidLength(digits)`.
   - `formatForDisplay(normalized11: String): String` — returns `"010 6057 5945"`.

3. **`UssdCodeBuilder`**:
   - `normalizeAmount(raw: String): String` — Arabic/Persian → ASCII, keeps digits only, trims leading zeros, caps length at 7 digits.
   - `validateAmount(raw: String): AmountResult` — `Empty`, `Valid(normalized: String)`, or `InvalidZero`.
   - `buildTransferCode(normalizedPhone: String, normalizedAmount: String): String` — returns `"*9*7*$normalizedPhone*$normalizedAmount#"`.
   - `buildBalanceCode(): String` — returns `"*9*13#"`.
   - `toDialUriString(ussdCode: String): String` — returns `"tel:" + ussdCode.replace("#", "%23")` (leaves `*` literal for MIUI/ColorOS/OneUI compatibility).

4. **`ContactsStateReducer` & `ContactsStore`**:
   - Single canonical normalized 11-digit key prevents duplicates across formats (`+20 10...` and `010...`).
   - `recordTransfer(state, number, label, amount, timestamp)`: inserts/updates Recent at top (preserving existing custom favorite label if `label` is blank), trims Recents to 10.
   - `toggleFavorite(state, number, label)`: adds/updates Favorite (max 20; if already at 20, returns an explicit `LimitReached` signal so UI informs the user instead of silently dropping data) or removes from Favorites while keeping Recent intact.
   - `renameFavorite(state, number, newLabel)` / `removeFavorite(state, number)` / `clearRecents(state)`.
   - Serialized using `org.json.JSONObject` / `org.json.JSONArray` with defensive parsing (corrupted JSON resets cleanly to empty state rather than crashing).

---

## 4. Edge Cases & Error Handling

| Edge Case | Handling |
|---|---|
| Arabic/Persian keyboard typing (`٠١٠...`) | Live `InputFilter` converts every character immediately to `0-9`; XML never restricts `android:digits` to ASCII-only. |
| WhatsApp message pasted or shared (`"حول 500 لـ +20 10 60575945"`) | `extractFromText()` extracts `01060575945` cleanly without merging `500`. |
| Bidi/RTL marks from WhatsApp/Contacts (`\u200E`, `\u200F`, `\u202A`) | Stripped in `DigitNormalizer` before parsing. |
| `+20010...` typo or 10-digit `1060575945` | Normalized cleanly to `01060575945`. |
| Dialer incompatibility with `%2A` on Xiaomi/Oppo | Only `#` is encoded as `%23`; `*` stays literal (`tel:*9*7*...%23`). |
| Device without Phone/Dialer app | Catch `ActivityNotFoundException`, auto-copy USSD code to clipboard, notify user. |
| Device without Contacts app or cancelled pick | Catch `ActivityNotFoundException`; ignore cancelled result silently. |
| Empty clipboard on Paste tap | Show brief toast (*«الحافظة فارغة»*) without modifying current field. |
| Tapping Recent with large previous amount | Fills **number only**; previous amount requires explicit tap on its separate pill button. |
| Android 12+ `PendingIntent` requirement | All Widget & Tile `PendingIntent`s set `FLAG_IMMUTABLE`. |
| Android 6 (API 23) lacking `TileService` & dynamic shortcuts | Tile guarded with API 24+ runtime/manifest handling; shortcuts use `ShortcutManagerCompat`. |

---

## 5. Dependencies & Build Configuration

- **Build Tool:** Gradle (Kotlin DSL) + Android Gradle Plugin + Kotlin JVM/Android plugins.
- **Runtime Dependencies (minimal):**
  - `androidx.core:core-ktx` (Compat helpers, `ShortcutManagerCompat`)
  - `androidx.appcompat:appcompat` (`AppCompatActivity`, `DayNight` theming)
- **Test Dependencies:**
  - `junit:junit` (pure JVM unit tests)
  - `org.json:json` (`testImplementation` only, so `ContactsStateReducer` JSON tests run on standard JVM without Android runtime!)
- **Release Minification:** R8 enabled (`isMinifyEnabled = true`, `isShrinkResources = true`) to achieve `< 2.5 MB` APK size.

---

## 6. Verification & Testing Plan

1. **Automated JVM Unit Tests (`./gradlew testDebugUnitTest`):**
   - `DigitNormalizerTest`: Arabic-Indic, Persian, mixed strings, bidi control characters.
   - `EgyptianPhoneParserTest`: `+20 10 60575945`, `002010...`, `+20010...`, `2010...`, `1060575945`, dashes/spaces/parens, WhatsApp prose with amounts (`"حول 500 على +20 10 60575945"`), carriers `010`/`011`/`012`/`015`, invalid prefixes (`013`, `014`, `02`), incomplete & overlong inputs, `3-4-4` visual formatting.
   - `UssdCodeBuilderTest`: valid amounts, Arabic amounts, leading zeros (`0050` → `50`), zero/empty rejection, max length cap, exact `*9*7*<num>*<amt>#` output, `*9*13#` output, and `%23`-only `tel:` URI (asserting `*` is NOT encoded as `%2A`).
   - `ContactsStateReducerTest`: deduplication, recents ordering & 10-item cap, favorites 20-item cap & `LimitReached`, rename/delete, JSON round-trip and malformed-JSON recovery.
2. **APK Build & Manifest Audit:**
   - Build minified release/debug APK via Gradle.
   - Verify APK size (`< 2.5 MB`) and inspect manifest permissions via `apkanalyzer` / `aapt2` to prove zero `INTERNET`, `CALL_PHONE`, or `READ_CONTACTS` permissions.
3. **Device / Manual QA Checklist (via `adb` if connected, or user device):**
   - Type Arabic numerals into Phone & Amount fields → immediate English digits.
   - Paste `"+20 10 60575945"` and a WhatsApp message with amount + number → clean `01060575945`.
   - Pick from Contacts → number + name populated with zero permission prompt.
   - Tap «تحويل الآن» → dialer opens with `*9*7*01060575945*100#` intact including `#`.
   - Tap «الرصيد» → dialer opens with `*9*13#`.
   - Add 4×1 Widget & resize to 4×2 → tap favorite → opens app with number filled & Amount focused.
   - Share text from another app → extracts number.
   - Add Quick Settings Tile → opens app from shade.
