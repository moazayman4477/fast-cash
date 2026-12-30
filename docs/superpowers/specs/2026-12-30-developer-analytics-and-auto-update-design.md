# Fast Cash — Developer Profile, PostHog Analytics & Auto-Update Design

- **Date:** 2026-12-30
- **Builds On:** `docs/superpowers/specs/2026-12-30-minimal-ui-and-actionable-widget-design.md`
- **Platform:** Android (Native Kotlin + XML Views, `minSdk = 23`, `targetSdk = 35`, `compileSdk = 35`) + Static Landing Page on Cloudflare Pages
- **Package ID:** `com.cashquick.ussd`
- **Live Landing Page:** `https://fast-cash-dy6.pages.dev` (Cloudflare Pages project `fast-cash`, connected to `moazayman4477/fast-cash` branch `main`, output dir `site`)
- **Analytics Platform:** PostHog (US Cloud, Project ID `857583`, Host `https://us.i.posthog.com`, Web SDK Host `https://us-assets.i.posthog.com`, Project Token `phc_CffXJY5Ygv2qejKoLAPjYXZRtS8PRvPkp98Kh9txhGvw`)

---

## 1. Goals & Scope

Add three focused, low-footprint subsystems to **Fast Cash** while keeping the UI calm, RTL-first, icon-consistent (zero emojis), and strictly lightweight (zero new Android runtime dependencies beyond `core-ktx` and `appcompat`, target release APK `< 1.4 MB`):

1. **About Developer & Update Settings Sheet** accessible from a quiet icon in `MainActivity`'s top bar.
2. **Privacy-Respecting PostHog Analytics** covering both the landing page (`site/index.html`) and the Android app/widget in a single dashboard.
3. **End-to-End Auto-Update Pipeline** (GitHub Actions signed release CI/CD → Cloudflare Pages static manifest + APK → Android in-app checker/downloader with user-selectable `AUTO_DOWNLOAD` vs `NOTIFY_ONLY` modes).

### Explicit User Decisions (Non-Negotiable)
- **Developer card identity:** Name `معاذ أيمن`, subtitle `UI/UX Designer & Developer`, LinkedIn `https://www.linkedin.com/in/moaz-ux/`, WhatsApp `01060057516` (`https://wa.me/201060057516`), Email `moazayman@email.com` (`mailto:moazayman@email.com`).
- **Landing page copy:** Do **NOT** modify the existing hero facts line (`أوفلاين 100% · بدون صلاحيات`) in `site/index.html`; leave it verbatim.
- **City insights on both app and website (no GPS, focus on City instead of Country):** Keep PostHog GeoIP enrichment enabled (do **NOT** set `$geoip_disable: true`) on both the Android app and `site/index.html` so PostHog automatically populates City (`$geoip_city_name`) and Governorate/Region (`$geoip_subdivision_1_name`) from IP without requesting any Android location/GPS permission. PostHog populates country alongside city automatically on ingest; dashboards focus on City rather than Country.
- **Zero financial PII:** The app MUST NEVER transmit phone numbers, wallet numbers, contact labels, or transfer amounts to PostHog or any other server.
- **Zero new Gradle runtime deps:** Use Android built-in `HttpURLConnection`, `org.json`, `JobScheduler`, `NotificationManager`, and `FileProvider` (from existing `androidx.core:core-ktx`).

---

## 2. Minimal Permissions & Security Model

### 2.1 Manifest Permissions Added
- `android.permission.INTERNET` — HTTPS requests to PostHog Cloud and `https://fast-cash-dy6.pages.dev`.
- `android.permission.POST_NOTIFICATIONS` — Update availability / ready-to-install notifications on Android 13+ (API 33+).
- `android.permission.REQUEST_INSTALL_PACKAGES` — Launching the Android system package installer for a verified update APK.

**Still strictly absent:** `CALL_PHONE`, `READ_CONTACTS`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `RECEIVE_BOOT_COMPLETED`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`. `android:allowBackup="false"` remains enabled.

### 2.2 Components & Intent Hardening
- **`FileProvider`:** `android:exported="false"`, `android:grantUriPermissions="true"`, authority `${applicationId}.fileprovider`, XML paths scoped strictly to `<cache-path name="updates" path="updates/" />` (never wildcard `/`).
- **`UpdateCheckJobService`:** `android:exported="false"`, `android:permission="android.permission.BIND_JOB_SERVICE"`.
- **Notifications & PendingIntents:** Always use `PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT` with explicit component intents targeting `MainActivity`.
- **External links (LinkedIn / WhatsApp / Email):** Opened with `Intent.ACTION_VIEW` / `Intent.ACTION_SENDTO` wrapped in `try/catch (ActivityNotFoundException)` with clipboard copy fallback + Arabic Toast.
- **Runtime permissions:** Follow 3-state flow (`checkSelfPermission` → rationale dialog → `ActivityResultContracts.RequestPermission` → Settings link on permanent denial). Never prompt on cold first launch; only prompt for `POST_NOTIFICATIONS` when the user opens the About/Updates sheet and opts in / enables alerts, and only redirect to `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` (scoped to `package:$packageName`) when the user taps **تثبيت الآن**.

### 2.3 Permanent Release Keystore
- `v1.0.0` was signed with the debug keystore. Generate a permanent PKCS12/JKS release keystore (`fastcash-release.jks`) locally once, add `*.jks`, `*.keystore`, and `keystore.properties` to `.gitignore`, and store credentials in GitHub Actions secrets (`RELEASE_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).
- `app/build.gradle.kts` reads signing credentials from environment variables (or local `keystore.properties` if present) and enables `buildFeatures { buildConfig = true }`, injecting `POSTHOG_API_KEY`, `POSTHOG_HOST`, and `UPDATE_MANIFEST_URL` (default `https://fast-cash-dy6.pages.dev/update.json`).
- **One-time transition:** Users upgrading from debug-signed `v1.0.0` to release-signed `v1.1.0` must uninstall `v1.0.0` once; from `v1.1.0` onward, all updates install seamlessly in place.

---

## 3. Unit 1 — About Developer & Update Settings UI

### 3.1 Entry Point in `MainActivity`
- Add a quiet `48dp` circular `ImageButton` (`btnAbout`, `ic_info.xml` 24dp outline vector matching existing stroke style) in the top bar right beside `btnBalance` (`FrameLayout` wrapper with a tiny `8dp` red dot `viewUpdateBadge`, `GONE` by default, `VISIBLE` only when an update is `AVAILABLE` or `READY_TO_INSTALL`).
- Also support opening the sheet directly when `MainActivity` receives `EXTRA_OPEN_ABOUT_UPDATES = true` (from update notifications), handled safely in both `onCreate` and `onNewIntent`.

### 3.2 Rounded RTL Dialog (`dialog_about_updates.xml`)
Uses existing `ThemeOverlay.CashQuick.Dialog` (`20dp` radius, Light & Dark `DayNight`, `IBM Plex Sans Arabic`, zero emojis, zero Material dependency):

1. **Header row:** App name `Fast Cash` + version badge (`v1.1.0`, LTR tabular numerals) + `48dp` close icon (`ic_clear`).
2. **Updates section card (`bg_input`, `14dp` radius):**
   - Current status line (e.g., `الإصدار الحالي محدث`, `يتوفر تحديث جديد v1.2.0`, `جاري التحميل... 65%`, `التحديث جاهز للتثبيت`, or brief error message).
   - Release notes text (visible when an update is available/ready and `releaseNotesAr` is non-blank).
   - Linear progress bar (visible only while downloading).
   - Two-option segmented selector / `RadioGroup` for update mode:
     - **تحميل تلقائي** *(default)* — Downloads verified update quietly in the background and alerts with a one-tap install notification.
     - **إشعار فقط** — Alerts when a new version is available and waits for explicit user tap to download.
   - Quiet explanatory microcopy: `أندرويد يتطلب ضغطة تأكيد واحدة لإتمام التثبيت.`
   - Primary action button adapts to state:
     - `UP_TO_DATE` / `ERROR` / `IDLE` → **فحص التحديثات الآن**
     - `AVAILABLE` → **تحميل وتثبيت**
     - `DOWNLOADING` → disabled **جاري التحميل...**
     - `READY_TO_INSTALL` → **تثبيت الآن** (signature red fill)
   - If `POST_NOTIFICATIONS` is denied on API 33+, show a compact inline row (**تفعيل إشعارات التحديث**) that runs the 3-state permission flow.
3. **Developer card (`bg_input`, `14dp` radius):**
   - Title: `معاذ أيمن` (`16sp` Bold, RTL)
   - Subtitle: `UI/UX Designer & Developer` (`12sp` Medium, muted, LTR)
   - Three full-width compact clickable rows (min `48dp` height, `bg_row_ripple`, crisp 24dp vector icons `ic_linkedin.xml`, `ic_whatsapp.xml`, `ic_mail.xml`):
     - **LinkedIn** — `linkedin.com/in/moaz-ux` → opens `https://www.linkedin.com/in/moaz-ux/`
     - **WhatsApp** — `01060057516` → opens `https://wa.me/201060057516`
     - **البريد الإلكتروني** — `moazayman@email.com` → opens `mailto:moazayman@email.com` (copies to clipboard on fallback)

---

## 4. Unit 2 — PostHog Analytics (Web + Android)

### 4.1 Pure-Kotlin Analytics Core & Android Adapter
- **`domain/AnalyticsModels.kt` & `domain/AnalyticsPayloadBuilder.kt`** (zero `android.*` imports, JVM unit-tested):
  - Enforces an explicit allowlist of event names and safe property keys (rejecting/stripping any accidental phone-like or sensitive keys!).
  - Builds PostHog `/batch/` JSON payload with:
    - `api_key`: configured PostHog project key
    - `batch`: array of events, each containing `event`, `distinct_id`, `timestamp` (ISO-8601 UTC), and `properties` with `"platform": "android"`, `"app_version"`, `"app_version_code"`, `"android_sdk"`, `"device_manufacturer"`, `"device_model"`, `"update_mode"`. (GeoIP stays enabled so PostHog derives City `$geoip_city_name` without any GPS permission; zero phone numbers, amounts, or contact labels are ever included.)
  - Queue management helper (bounded max 100 events, FIFO drop-oldest).
- **`data/AnalyticsStore.kt`:** Thin `SharedPreferences` (`cash_quick_analytics`, `MODE_PRIVATE`) storing:
  - Random anonymous `distinct_id` (UUID v4 created once per install).
  - `first_open_sent: Boolean`.
  - `last_seen_version_code: Int` (detects `app_updated` transitions).
  - Serialized pending event queue JSON.
- **`analytics/PostHogClient.kt`:** Singleton thin wrapper:
  - No-ops silently when `BuildConfig.POSTHOG_API_KEY.isBlank()` or `BuildConfig.POSTHOG_HOST.isBlank()`.
  - `track(event, props)` enqueues immediately on caller thread (synchronized, fast) and schedules an asynchronous flush on a single background daemon thread (`Executors.newSingleThreadExecutor`) with `HttpURLConnection` POST to `{host}/batch/` (connect timeout `5s`, read timeout `5s`).
  - On HTTP `2xx`, removes flushed batch from queue; on network error or `5xx`, keeps events queued for the next flush; on `4xx`, drops the rejected batch to avoid infinite retry loops.
  - Because `WidgetActionActivity` and `QuickTransferWidgetProvider` can enqueue events without launching `MainActivity`, widget calls enqueue synchronously to `SharedPreferences` and trigger best-effort async flush (using `goAsync()` only if needed? Safer: enqueue synchronously and flush on next `MainActivity` open OR inside the periodic `UpdateCheckJobService` / `WidgetActionActivity` thread so broadcast ANRs never happen!).

### 4.2 Android Events Catalog (Strict Zero-PII)
| Event | When Fired | Safe Properties |
|---|---|---|
| `app_first_open` | Once per install on first `MainActivity` launch | `is_first_install: true` |
| `app_updated` | First launch where `versionCode > last_seen_version_code` | `from_version_code`, `to_version_code` |
| `app_opened` | `MainActivity.onResume` (throttled ≥ 5 min session gap or new day) | `source` (`launcher` / `widget` / `shortcut` / `share` / `notification`), `favorites_count` |
| `transfer_initiated` | Valid transfer dialed from app or widget | `source` (`app` / `widget`), `carrier` (`vodafone` / `other`) |
| `balance_checked` | Balance USSD `*9*13#` dialed | `source` (`app` / `widget`) |
| `ussd_copied` | Ready USSD code copied in app | `source: "app"` |
| `favorite_saved` | Favorite added (not renamed) | `favorites_count` |
| `favorite_removed` | Favorite removed | `favorites_count` |
| `developer_link_clicked` | User taps LinkedIn / WhatsApp / Email | `channel` (`linkedin` / `whatsapp` / `email`) |
| `update_mode_changed` | User switches auto-download vs notify-only | `mode` (`auto_download` / `notify_only`) |
| `update_check_result` | Remote manifest check finishes | `status` (`up_to_date` / `available` / `error`), `remote_version_code` (if present) |
| `update_downloaded` | APK finishes download + passes SHA-256 & cert check | `target_version_code`, `target_version_name`, `auto` |
| `update_install_prompted` | System installer launched for update | `target_version_code` |

### 4.3 Landing Page (`site/index.html`) Instrumentation
- Insert non-blocking PostHog JS snippet configured with `api_key: "phc_CffXJY5Ygv2qejKoLAPjYXZRtS8PRvPkp98Kh9txhGvw"`, `api_host: "https://us.i.posthog.com"`, and `ui_host: "https://us.posthog.com"` (loaded from `https://us-assets.i.posthog.com`).
- Track automatically: `$pageview` (unique visitors, referrers, city/region from IP, devices/browsers).
- Track custom events:
  - `apk_download_clicked`: `{ version, source: "hero_cta" }` on `.download-btn` click.
  - `widget_demo_interacted`: `{ action }` (`digit`, `pill`, `paste`, `contact`, `balance`, `clear`, `open`, `dial`), throttled to once per action type per page load so dashboard counts stay clean.
- Keep the existing hero text and `أوفلاين 100% · بدون صلاحيات` facts line **completely unchanged**.

---

## 5. Unit 3 — Auto-Update Engine & CI/CD Pipeline

### 5.1 Static Update Manifest (`site/update.json`) & Caching (`site/_headers`)
Served at `https://fast-cash-dy6.pages.dev/update.json`:
```json
{
  "versionCode": 2,
  "versionName": "1.1.0",
  "apkUrl": "https://fast-cash-dy6.pages.dev/FastCash.apk?v=2",
  "sha256": "<64-char lowercase hex>",
  "sizeBytes": 1300000,
  "releaseNotesAr": "إضافة بطاقة المطوّر وإعدادات التحديث التلقائي والتحليلات.",
  "releasedAt": "2026-12-30T15:00:00Z"
}
```
Update `site/_headers`:
```
/update.json
  Content-Type: application/json; charset=utf-8
  Cache-Control: no-store, no-cache, must-revalidate

/FastCash.apk
  Content-Type: application/vnd.android.package-archive
  Content-Disposition: attachment; filename="FastCash.apk"
  Cache-Control: public, max-age=300
```

### 5.2 Pure-Kotlin Update Domain & State Machine
- **`domain/UpdateModels.kt`:**
  - `enum class UpdateMode { AUTO_DOWNLOAD, NOTIFY_ONLY }`
  - `data class UpdateManifest(versionCode, versionName, apkUrl, sha256, sizeBytes, releaseNotesAr, releasedAt)`
  - `enum class UpdatePhase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY_TO_INSTALL, ERROR }`
  - `data class UpdateState(mode, phase, lastCheckedAtMs, lastNotifiedVersionCode, remoteManifest, downloadedVersionCode, downloadProgressPct, errorMessage)`
- **`domain/UpdatePolicy.kt`** (zero `android.*` imports, JVM unit-tested):
  - `parseManifest(json: String): UpdateManifest?` — requires `https://` `apkUrl` hosted on `fast-cash-dy6.pages.dev` (allowlist!), positive `versionCode`, non-blank `versionName`, valid 64-hex `sha256`.
  - `isUpdateAvailable(currentVersionCode: Int, manifest: UpdateManifest): Boolean`
  - `shouldAutoCheck(lastCheckedAtMs: Long, nowMs: Long, intervalMs: Long = 6h): Boolean`
  - `shouldNotify(lastNotifiedVersionCode: Int, targetVersionCode: Int): Boolean`
  - `isExpectedSha256(computedHex: String, expectedHex: String): Boolean` (constant-time lowercase comparison).

### 5.3 Android Update Infrastructure (`update/`)
- **`data/UpdateStore.kt`:** Thin `SharedPreferences` (`cash_quick_update`, `MODE_PRIVATE`) storing `UpdateMode`, `lastCheckedAtMs`, `lastNotifiedVersionCode`, cached remote manifest JSON, and `downloadedVersionCode`.
- **`update/UpdateManager.kt`:** Coordinates checking, downloading, integrity verification, cache cleanup, notifications, and launching the installer:
  1. **Check:** Downloads `BuildConfig.UPDATE_MANIFEST_URL` over HTTPS (10s timeout), validates via `UpdatePolicy.parseManifest`. If `remote.versionCode <= BuildConfig.VERSION_CODE`, clears any stale downloaded APKs and moves to `UP_TO_DATE`.
  2. **Branch on mode:**
     - If `AUTO_DOWNLOAD` (and APK for `remote.versionCode` is not already verified on disk): downloads to `cacheDir/updates/FastCash-<versionCode>.apk` (via temp `.part` file renamed on completion), tracks progress callbacks for open UI, verifies SHA-256 + `PackageArchiveInfo` (`packageName == "com.cashquick.ussd"`, `versionCode == remote.versionCode`, signing cert SHA-256 matches installed app's signing cert!). On pass → saves `READY_TO_INSTALL` and posts notification «التحديث vX.Y.Z جاهز — اضغط للتثبيت» (once per `versionCode`). On fail → deletes temp file and moves to `ERROR`.
     - If `NOTIFY_ONLY`: saves `AVAILABLE` and posts notification «يتوفر تحديث جديد vX.Y.Z» (once per `versionCode`).
  3. **Install:** Checks `Build.VERSION.SDK_INT >= O && !packageManager.canRequestPackageInstalls()` → shows Arabic explanation dialog redirecting to `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` (`package:$packageName`). Otherwise builds `content://` URI via `FileProvider` and starts `Intent(Intent.ACTION_VIEW)` with `application/vnd.android.package-archive`, `FLAG_GRANT_READ_URI_PERMISSION`, `FLAG_ACTIVITY_NEW_TASK`.
  4. **In-memory observable listener:** Lightweight listener callback (with main-thread `Handler` dispatch) so an open About/Updates dialog reflects live download progress and state changes.
- **`update/UpdateCheckJobService.kt`:** Scheduled via `JobScheduler` (job ID `4001`, periodic `24h`, `NETWORK_TYPE_ANY`, `setPersisted(false)`). Runs update check + flushes queued PostHog events on a background executor, then calls `jobFinished(params, false)`.
- **`update/UpdateNotifier.kt`:** Creates notification channel `fast_cash_updates` (API 26+, default importance), posts clean monochrome-icon notifications (`ic_quick_tile` / `ic_update`) with explicit immutable `PendingIntent` opening `MainActivity` with `EXTRA_OPEN_ABOUT_UPDATES = true` (or triggering install/download action). Checks `POST_NOTIFICATIONS` dynamically on API 33+ and catches `SecurityException`.

### 5.4 GitHub Actions Release Pipeline (`.github/workflows/release.yml`)
Triggered on `push.tags: ["v*"]` and `workflow_dispatch`:
1. Checkout repo with `contents: write` permission.
2. Setup JDK 17 (`actions/setup-java@v4`) and Gradle cache (`gradle/actions/setup-gradle@v4`).
3. Run `./gradlew :app:testDebugUnitTest`.
4. Decode `RELEASE_KEYSTORE_BASE64` to a temp file outside the workspace (`$RUNNER_TEMP/release.jks`), verify all required signing secrets are present.
5. Build `./gradlew :app:assembleRelease` passing `POSTHOG_API_KEY` and `POSTHOG_HOST` via Gradle properties / env vars.
6. Verify APK signature with `apksigner verify` and extract `versionCode`, `versionName`, `sha256`, and `sizeBytes`.
7. Create/update GitHub Release (`gh release create` / `upload --clobber`) with `FastCash.apk` attached.
8. Copy signed APK to `site/FastCash.apk`, generate `site/update.json` (preserving commit message or workflow input release notes in Arabic), and update `Android · vX.Y.Z` in `site/index.html`.
9. Commit and push updated `site/` files to `main` (uses `[skip ci]`; workflow only listens to `v*` tags anyway so no loop is possible). Cloudflare Pages auto-deploys `site/` to `https://fast-cash-dy6.pages.dev`!
10. Clean up temp keystore file in `if: always()`.

---

## 6. Verification Plan

1. **JVM Unit Tests (`./gradlew :app:testDebugUnitTest`):**
   - Retain all existing tests.
   - Add `AnalyticsPayloadBuilderTest`: verifies JSON schema, GeoIP enabled (no `$geoip_disable`), zero-PII key allowlist filtering (phone/amount/label dropped), queue FIFO bounding (max 100), and blank-API-key guard.
   - Add `UpdatePolicyTest`: verifies valid/malformed `update.json` parsing, HTTPS + host allowlist rejection, `isUpdateAvailable`, `shouldAutoCheck`, `shouldNotify`, and constant-time SHA-256 comparison.
2. **Release Build & Security Audit:**
   - Verify `./gradlew :app:assembleRelease` succeeds with R8 minification & resource shrinking, APK size `< 1.4 MB`.
   - Verify `aapt2 dump permissions` contains only `INTERNET`, `POST_NOTIFICATIONS`, `REQUEST_INSTALL_PACKAGES` (plus AndroidX internal dynamic receiver signature permission) — ZERO `CALL_PHONE`, `READ_CONTACTS`, storage, or boot permissions.
   - Verify zero Unicode emojis in `app/src/main/res/` and `app/src/main/java/`.
   - Verify `site/index.html` retains `أوفلاين 100% · بدون صلاحيات` unchanged.
   - Verify `site/update.json` matches built APK's exact `versionCode`, `versionName`, `sha256`, and `sizeBytes`.
   - Verify `apksigner verify` passes on the signed release APK.
3. **End-to-End Smoke Verification:**
   - Verify live deployment on `https://fast-cash-dy6.pages.dev/update.json` returns `200 OK` with `no-store` cache header.
   - Verify GitHub Actions YAML passes syntax/lint checks (`gh` / Python YAML parse).
