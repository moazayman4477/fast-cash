# كاش سريع (Cash Quick) — Minimal Icon-First UI & Actionable Keypad Widget Specification

- **Date:** 2026-12-30
- **Builds On:** `docs/superpowers/specs/2026-12-29-vodafone-cash-quick-transfer-design.md`
- **Platform:** Android (Native Kotlin + XML Views, 100% Offline, `minSdk = 23`, `targetSdk = 35`, `compileSdk = 35`)
- **Package ID:** `com.cashquick.ussd`
- **Design Skills Applied:** `impeccable` (product register), `distill`, `typeset`, `ui-ux-pro-max`, `mobile-android-design`

---

## 1. Goals & Non-Negotiable Constraints

Upgrade «كاش سريع» into an ultra-minimal, icon-first financial utility with **IBM Plex Sans Arabic** typography and a **fully actionable `4×4` Home Screen Keypad Widget** that completes transfers directly from the Home Screen without opening the main app.

**Preserved Non-Negotiable Constraints:**
1. **100% Offline & Zero Sensitive Permissions:** ZERO `INTERNET`, ZERO `CALL_PHONE`, ZERO `READ_CONTACTS` in merged `AndroidManifest.xml`; `android:allowBackup="false"`.
2. **Ultra-Lightweight:** Pure Kotlin + XML Views + `org.json` + `SharedPreferences` + runtime deps strictly `androidx.core:core-ktx` and `androidx.appcompat:appcompat`. Minified release APK `< 2.5 MB` (target `~1.1 MB` with bundled fonts).
3. **Zero Emojis Anywhere:** Every single icon in the app and widget MUST be a crisp, consistent Android `VectorDrawable` XML (24×24 viewport, `2dp` rounded-stroke outline style for controls; filled style only for active/primary states). No Unicode emojis or text glyphs (`★`, `🕒`, `⌫`, `×`) used as UI icons.
4. **RTL/LTR Discipline:** Overall Arabic RTL layout with explicit `android:textDirection="ltr"` on phone input, formatted review badge, amount input, live USSD code preview, widget display fields, and BiDi isolate marks (`&#x2066;...&#x2069;` / `\u200E`) on mixed RTL/LTR strings.
5. **Financial Safety Rules:**
   - Decimal fractions (`.` / `٫`) ignored on amount normalization/paste; negative amounts (`-` / `−`) rejected.
   - Any positive integer `>= 1` up to 7 digits (`1..9999999`); NO `< 5 EGP` warning; quick amount pills `100`/`200`/`500`/`1000` replace (never accumulate).
   - `%23`-only `tel:` URI encoding (`*` stays literal).
   - Tapping a Recent row fills phone number ONLY; previous amount fills ONLY when explicitly tapping its separate pill button.
   - External intent launches (Widget Favorite, Shortcut, Share) clear stale `etAmount` unless `EXTRA_PREFILL_AMOUNT` is explicitly passed from the Widget's "Open App" draft-transfer button.

---

## 2. Typography & Visual Design System

### 2.1 Bundled Offline Font: IBM Plex Sans Arabic
Bundle 3 official OFL weights from Google Fonts (`app/src/main/res/font/`) covering Arabic, Latin/English, and tabular numerals (`tnum`) in one unified typeface:
- `ibm_plex_sans_arabic_regular.ttf` (400)
- `ibm_plex_sans_arabic_medium.ttf` (500)
- `ibm_plex_sans_arabic_bold.ttf` (700)
- `ibm_plex_sans_arabic.xml` (`<font-family>` with both `android:` and `app:` attributes for API 23–35 compatibility)

Set `android:fontFamily` and `fontFamily` to `@font/ibm_plex_sans_arabic` on `Base.Theme.CashQuick` so all text, inputs, and dialogs inherit it automatically. Explicitly assign `@font/ibm_plex_sans_arabic_medium` for chips/metadata and `@font/ibm_plex_sans_arabic_bold` for display inputs, USSD preview, and keypad digits for exact API 23–35 weight consistency.

*Platform note:* Android `RemoteViews` (Home Screen Widgets) cannot load app-bundled `res/font/*.ttf` into launcher processes; the widget uses clean `sans-serif-medium` with `tnum` matching IBM Plex's geometric proportions.

### 2.2 Refined Minimal Palette & Radii (Light & Dark `DayNight`)
- **Corner Radii (harmonious, restrained, matched ripple masks):**
  - Outer cards, dialogs, and Home Screen Widget container: **`20dp`**
  - Inputs, live code preview strip, primary CTA button, list rows, keypad keys: **`14dp`**
  - Quick amount pills, favorite chips, carrier badges, circular icon buttons: **`999dp` / oval**
- **Colors:**
  - Light: canvas `#F7F7F8`, card `#FFFFFF`, input/key `#F2F3F5`, hairline stroke `#E8E9ED`, input stroke `#DFE1E6`, brand red `#E60000`, soft red `#FFF0F0`, soft red stroke `#FFD4D4`, primary text `#141417`, secondary text `#646873`, hint `#9499A6`.
  - Dark: canvas `#0E0E11`, card `#18181D`, input/key `#23232A`, hairline stroke `#292932`, input stroke `#33333F`, brand red fill `#E52E2E` (WCAG AA `>= 4.5:1` with white foreground), brand red accent/text `#FF4D4D`, soft red `#2B1417`, soft red stroke `#542329`, primary text `#F4F4F6`, secondary text `#9CA3AF`, hint `#6E7482`.
- **Touch Targets & Accessibility:** Every interactive icon button and pill has a `>= 48dp` touch target (`minWidth="48dp"`, `minHeight="48dp"`), descriptive Arabic `contentDescription`, and `TooltipCompat.setTooltipText(...)` for long-press discoverability.

### 2.3 Unified Vector Icon Library (`app/src/main/res/drawable/ic_*.xml`)
All 14 UI icons share a `24dp` viewport and consistent rounded `2dp` stroke language (zero emojis):
- `ic_wallet_balance.xml` — Balance inquiry (`*9*13#`)
- `ic_paste.xml` — Smart clipboard paste
- `ic_contacts.xml` — Contact picker
- `ic_copy.xml` — Copy USSD code
- `ic_dial.xml` — Primary transfer/dial CTA (filled white on red)
- `ic_clear.xml` — Clear input / reset widget draft
- `ic_star_outline.xml` & `ic_star_filled.xml` — Toggle favorite
- `ic_history.xml` — Recents section icon header
- `ic_delete.xml` — Clear all recents
- `ic_backspace.xml` — Widget keypad backspace
- `ic_open_app.xml` — Open full `MainActivity` from widget
- `ic_phone_field.xml` — Leading phone affordance inside phone field
- `ic_amount_field.xml` — Leading currency affordance inside amount field
- `ic_quick_tile.xml` — Monochrome Quick Settings Tile bolt

---

## 3. Ultra-Minimal Icon-First Main Screen (`MainActivity`)

Stripped of all redundant labels, captions, and empty-state walls of text:

1. **Top Bar (single quiet row):**
   - Start: «كاش سريع» (`20sp` Bold, IBM Plex Sans Arabic).
   - End: `48dp` circular **Balance Icon Button** (`ic_wallet_balance`, tooltip `"الرصيد (*9*13#)"`) → dials `*9*13#`.
2. **Primary Transfer Card (`20dp` radius):**
   - **Attached Contact Pill** (shown ONLY when a contact/favorite name is associated with the current phone number).
   - **Phone Input Box (`56dp` height, `14dp` radius, NO `"رقم المحفظة"` eyebrow):**
     - Leading subtle `ic_phone_field` icon.
     - `EditText` (`010 0000 0000`, `20sp` Bold, LTR, `tnum`).
     - Trailing `48dp` `ic_clear` button (visible ONLY when non-empty).
   - **Compact Status & Icon Action Row (directly beneath phone input):**
     - Start (weight 1): Carrier badge + formatted `010 6057 5945` review (when valid), or counter `7 / 11` (when incomplete), or red inline validation error (when invalid).
     - End: 3 crisp `48dp` circular icon buttons — **Star** (`ic_star_outline`/`ic_star_filled`), **Paste** (`ic_paste`), **Contacts** (`ic_contacts`). Zero text labels.
   - **Amount Input Box (`56dp` height, `14dp` radius, NO `"المبلغ (جنيه)"` eyebrow):**
     - Leading subtle `ic_amount_field` icon.
     - `EditText` (`0`, `24sp` Bold, LTR, `tnum`).
     - Trailing subtle `ج.م` unit cue (`13sp` Medium, muted).
   - **Quick Amount Pills:** 4 equal-width `48dp`-touch-target (`36dp` visual inset) pills: `100` · `200` · `500` · `1000` (replace amount, highlight active pill).
   - **Inline Live USSD Code Preview + Copy Icon (NO `"الكود الجاهز"` eyebrow):**
     - Single `14dp` soft-tinted strip displaying `*9*7*01060575945*200#` (`17sp` Bold, LTR, `tnum`) alongside a trailing `48dp` **Copy Icon Button** (`ic_copy`). Tapping either the strip or the copy icon validates & copies the USSD code.
   - **Single Primary CTA (`56dp` height, `14dp` radius, full-width signature red):**
     - Centered crisp `ic_dial` vector icon (with `contentDescription="@string/btn_transfer"` and long-press tooltip `"تحويل الآن"`). No competing secondary button beside it.
3. **Progressive-Disclosure Favorites & Recents (Zero Empty-State Cards):**
   - **Favorites Strip (`HorizontalScrollView`):** Hidden (`GONE`) when empty! When ≥ 1 favorite exists, displays a clean `ic_star_filled` icon marker + horizontally scrollable rounded chips (`label` or `010 6057 5945` + tiny carrier color dot). Tap fills phone & focuses amount; long-press shows Rename / Delete dialog.
   - **Recents Card (`20dp` radius):** Hidden (`GONE`) when empty! When ≥ 1 recent exists, header shows crisp `ic_history` vector icon on start and `48dp` `ic_delete` trash icon on end (confirmation dialog before clearing). Each row preserves the Recents safety rule (row tap fills phone only; separate `200` amount pill fills phone + amount; `ic_star_*` toggles favorite).

---

## 4. Actionable `4×4` Home Screen Keypad Widget

A complete transfer pad living directly on the user's Home Screen so everyday transfers never require opening `MainActivity`.

### 4.1 Layout (`widget_quick_transfer.xml` — `4×4` default, resizable `4×3` to `5×5`)
- **Widget Metadata (`quick_transfer_widget_info.xml`):**
  - `targetCellWidth="4"`, `targetCellHeight="4"`
  - `minWidth="250dp"`, `minHeight="250dp"`
  - `minResizeWidth="220dp"`, `minResizeHeight="220dp"`
  - `resizeMode="horizontal|vertical"`, `updatePeriodMillis="0"`, `widgetCategory="home_screen"`
- **Row 1 — Dual Interactive Display Strip (`46dp` height):**
  - **Phone Display Box (`weight 1.65`):** Shows formatted number (`010 6057 5945`) + contact label / placeholder (`010 0000 0000`), `LTR`. Highlighted red border (`bg_widget_field_active`) when `activeField == PHONE`; subtle border (`bg_widget_field`) otherwise. Tapping switches focus to `PHONE`.
  - **Amount Display Box (`weight 1`):** Shows entered amount (`250`) or `0` placeholder, `LTR`. Highlighted red border when `activeField == AMOUNT`. Tapping switches focus to `AMOUNT`.
- **Row 2 — 5-Icon Action Bar (`38dp` height, all `ImageView` vector icons, zero text):**
  1. `ic_paste` — Silent clipboard paste into Widget Phone box
  2. `ic_contacts` — System Contact Picker into Widget Phone box
  3. `ic_wallet_balance` — Direct balance dial (`*9*13#`)
  4. `ic_clear` — Reset Widget draft (phone & amount)
  5. `ic_open_app` — Open `MainActivity` carrying current Widget draft
- **Row 3 — Context-Smart Quick Strip (`32dp` height):**
  - When `activeField == PHONE` and Favorites exist: shows up to **4 Favorite chips** (tapping a chip fills Phone + label inside the Widget and switches focus to `AMOUNT`).
  - When `activeField == AMOUNT` (or Favorites are empty): shows **`100` · `200` · `500` · `1000`** quick amount pills (tapping replaces Amount right inside the Widget).
- **Rows 4–7 — Responsive `3×4` Numeric Keypad (4 weighted rows, `layout_weight="1"` each):**
  - Row 4: `1` · `2` · `3`
  - Row 5: `4` · `5` · `6`
  - Row 6: `7` · `8` · `9`
  - Row 7: **`ic_backspace`** (`ImageView`) · `0` · **Transfer/Dial CTA (`ImageView` with `ic_dial`)**
  - The Transfer/Dial key switches between vibrant red (`bg_widget_dial_ready`) when `WidgetDraftReducer.isReadyToDial(draft)` is true and muted red-tinted surface (`bg_widget_dial_idle`) when incomplete.

### 4.2 Architecture & Android API 23–35 Compliance
- **Pure Kotlin Domain (`domain/WidgetDraftModels.kt` & `domain/WidgetDraftReducer.kt`):**
  - Zero `android.*` imports; fully JVM unit-tested!
  - `WidgetField` (`PHONE`, `AMOUNT`), `WidgetDraftState(phoneDigits, phoneLabel, amountDigits, activeField)`.
  - `WidgetDraftReducer`: `appendDigit`, `backspace`, `selectField`, `setQuickAmount`, `applyContact`, `clearAll`, `isReadyToDial`, `toJson`, `fromJson`.
  - Auto-advances `activeField` from `PHONE` to `AMOUNT` once an 11-digit valid Egyptian phone number is typed or applied via Paste/Contacts/Favorites.
- **Persistence (`data/WidgetDraftStore.kt`):**
  - Thin `SharedPreferences` (`cash_quick_widget_draft`, `MODE_PRIVATE`) adapter over `WidgetDraftReducer`.
- **Direct In-Widget Updates (`integration/QuickTransferWidgetProvider.kt`):**
  - Handles explicit component broadcasts (`ACTION_DIGIT`, `ACTION_BACKSPACE`, `ACTION_CLEAR_ALL`, `ACTION_SELECT_PHONE`, `ACTION_SELECT_AMOUNT`, `ACTION_QUICK_AMOUNT`, `ACTION_SELECT_FAV`) directly in `onReceive()` with zero Activity launch.
  - All `PendingIntent`s set `FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE` with distinct request codes per button.
  - Only `APPWIDGET_UPDATE` stays in `AndroidManifest.xml` `<intent-filter>` (custom draft actions stay implicit-broadcast-free).
- **Invisible Translucent Action Helper (`integration/WidgetActionActivity.kt`):**
  - Declared `android:exported="false"`, `android:excludeFromRecents="true"`, `android:taskAffinity=""`, `android:theme="@style/Theme.CashQuick.Transparent"` (zero dim, zero animation, transparent window).
  - Handles 4 user-initiated `PendingIntent.getActivity` clicks (100% Android 10–15 Background Activity Launch compliant):
    1. `ACTION_WIDGET_PASTE`: waits for `onWindowFocusChanged(true)` (Android 10–15 clipboard focus requirement), reads clipboard, extracts Egyptian phone number via `EgyptianPhoneParser.extractFromText()`, updates `WidgetDraftStore`, refreshes Widget, shows brief Toast, finishes invisibly.
    2. `ACTION_WIDGET_PICK_CONTACT`: launches `Intent.ACTION_PICK` on `ContactsContract.CommonDataKinds.Phone.CONTENT_URI` (zero `READ_CONTACTS` permission), writes picked contact into `WidgetDraftStore`, refreshes Widget, finishes invisibly back to Home Screen.
    3. `ACTION_WIDGET_DIAL`: validates `WidgetDraftState`; if valid, builds `*9*7*<phone>*<amount>#`, records transfer in `ContactsStore` (refreshing shortcuts if favorite label backfilled), clears Widget draft, refreshes Widget, launches `Intent.ACTION_DIAL` (with clipboard copy fallback), and finishes. If invalid/incomplete, focuses the offending field in `WidgetDraftStore`, refreshes Widget, shows validation Toast, and finishes.
    4. `ACTION_WIDGET_BALANCE`: launches `Intent.ACTION_DIAL` for `tel:*9*13%23` (with clipboard copy fallback) and finishes.

---

## 5. Verification Plan

1. **Automated JVM Unit Tests (`./gradlew :app:testDebugUnitTest`):**
   - Retain all 34 existing unit tests (`DigitNormalizerTest`, `EgyptianPhoneParserTest`, `UssdCodeBuilderTest`, `ContactsStateReducerTest`, `DigitInputFiltersTest`).
   - Add comprehensive `WidgetDraftReducerTest` covering digit entry in `PHONE`/`AMOUNT`, 11-digit auto-advance to `AMOUNT`, leading-zero prevention in `AMOUNT`, 7-digit cap, `backspace` behavior (never bleeding from empty `AMOUNT` into `PHONE`), `setQuickAmount`, `applyContact` with WhatsApp/international formats & invalid rejection, `isReadyToDial`, `clearAll`, and JSON round-trip / malformed-JSON recovery.
2. **Resource, Font & Release APK Audit:**
   - Verify all 3 IBM Plex Sans Arabic TTFs contain both Arabic and Latin glyphs and compile cleanly.
   - Verify ZERO Unicode emojis exist anywhere in `app/src/main/res/` or `app/src/main/java/`.
   - Build R8-minified `app/build/outputs/apk/release/app-release.apk`, confirm size `< 2.5 MB`, confirm `aapt2 dump permissions` contains ZERO `INTERNET`, `CALL_PHONE`, or `READ_CONTACTS`, confirm `allowBackup="false"`, and confirm `apksigner verify` passes.
