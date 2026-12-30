# Developer Card, PostHog Analytics & Auto-Update Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an About Developer & Update Settings dialog (LinkedIn, WhatsApp, email, update mode switcher), zero-PII PostHog analytics across both the Android app/widget and landing page (`site/index.html`), and an end-to-end auto-update pipeline (GitHub Actions signed release → Cloudflare Pages `site/update.json` + APK → Android verified in-app updater).

**Architecture:** All logic splits into pure-Kotlin JVM-testable domain classes (`AnalyticsPayloadBuilder`, `UpdatePolicy`), thin `SharedPreferences` adapters (`AnalyticsStore`, `UpdateStore`), minimal Android runtime adapters (`PostHogClient`, `UpdateManager`, `UpdateNotifier`, `UpdateCheckJobService`), and a single rounded RTL `AlertDialog` (`AboutUpdatesDialog`) reusing existing drawables and IBM Plex Sans Arabic typography.

**Tech Stack:** Native Android Kotlin, XML Views, `androidx.core:core-ktx:1.15.0`, `androidx.appcompat:appcompat:1.7.0`, `org.json`, `HttpURLConnection`, `JobScheduler`, `FileProvider`, PostHog US Cloud (`https://us.i.posthog.com`), Cloudflare Pages (`https://fast-cash-dy6.pages.dev`), GitHub Actions.

## Global Constraints

- `minSdk = 23`, `targetSdk = 35`, `compileSdk = 35`, `applicationId = "com.cashquick.ussd"`.
- Bump version to `versionCode = 2`, `versionName = "1.1.0"`.
- Zero new Gradle runtime dependencies (strictly `core-ktx:1.15.0` and `appcompat:1.7.0`).
- Zero Unicode emojis in `app/src/main/res/` and `app/src/main/java/`; use `VectorDrawable` XMLs (24dp viewport, 2dp rounded stroke).
- Manifest permissions added ONLY: `INTERNET`, `POST_NOTIFICATIONS`, `REQUEST_INSTALL_PACKAGES` (no `CALL_PHONE`, `READ_CONTACTS`, storage, boot, wake-lock, or `ACCESS_NETWORK_STATE`). Keep `android:allowBackup="false"`.
- Developer identity: `معاذ أيمن`, `UI/UX Designer & Developer`, LinkedIn `https://www.linkedin.com/in/moaz-ux/`, WhatsApp `01060057516` (`https://wa.me/201060057516`), Email `moazayman@email.com` (`mailto:moazayman@email.com`).
- Landing page copy: Do NOT modify `أوفلاين 100% · بدون صلاحيات` in `site/index.html`.
- PostHog US Cloud config: Token `phc_CffXJY5Ygv2qejKoLAPjYXZRtS8PRvPkp98Kh9txhGvw`, Host `https://us.i.posthog.com`, Web SDK Host `https://us-assets.i.posthog.com`, UI Host `https://us.posthog.com`.
- Keep PostHog GeoIP enabled (no `$geoip_disable: true`) on both app and website so City (`$geoip_city_name`) is recorded without GPS permissions; never include phone numbers, wallet numbers, amounts, or contact labels in any event.
- Release APK target `< 1.4 MB`, signed with permanent release keystore (never committed to git).

---

### Task 1: Pure-Kotlin Analytics Payload Builder & Tests

**Files:**
- Create: `app/src/main/java/com/cashquick/ussd/domain/AnalyticsModels.kt`
- Create: `app/src/main/java/com/cashquick/ussd/domain/AnalyticsPayloadBuilder.kt`
- Test: `app/src/test/java/com/cashquick/ussd/domain/AnalyticsPayloadBuilderTest.kt`

**Interfaces:**
- Produces:
  - `data class AnalyticsEvent(val event: String, val timestampIso: String, val properties: Map<String, Any>)`
  - `data class DeviceContext(val appVersion: String, val appVersionCode: Int, val androidSdk: Int, val manufacturer: String, val model: String, val updateMode: String)`
  - `AnalyticsPayloadBuilder.ALLOWED_EVENTS: Set<String>`
  - `AnalyticsPayloadBuilder.ALLOWED_PROPERTY_KEYS: Set<String>`
  - `AnalyticsPayloadBuilder.MAX_QUEUE_SIZE = 100`
  - `AnalyticsPayloadBuilder.sanitizeEvent(event: String, rawProps: Map<String, Any?>, context: DeviceContext, timestampIso: String): AnalyticsEvent?`
  - `AnalyticsPayloadBuilder.enqueue(queue: List<AnalyticsEvent>, item: AnalyticsEvent, maxSize: Int = MAX_QUEUE_SIZE): List<AnalyticsEvent>`
  - `AnalyticsPayloadBuilder.buildBatchPayloadJson(apiKey: String, distinctId: String, events: List<AnalyticsEvent>): String?`
  - `AnalyticsPayloadBuilder.queueToJson(events: List<AnalyticsEvent>): String`
  - `AnalyticsPayloadBuilder.queueFromJson(raw: String?): List<AnalyticsEvent>`
  - `AnalyticsPayloadBuilder.formatIsoUtc(epochMs: Long): String`

- [ ] Write `AnalyticsModels.kt`, `AnalyticsPayloadBuilder.kt`, and `AnalyticsPayloadBuilderTest.kt` testing allowlist enforcement, PII stripping (phone/amount/label dropped), GeoIP enabled (no `$geoip_disable`), FIFO queue cap, blank API key guard, ISO UTC formatting, and JSON round-trip/malformed recovery.
- [ ] Run `./gradlew :app:testDebugUnitTest` and verify PASS.

### Task 2: Pure-Kotlin Update Manifest & Policy Engine & Tests

**Files:**
- Create: `app/src/main/java/com/cashquick/ussd/domain/UpdateModels.kt`
- Create: `app/src/main/java/com/cashquick/ussd/domain/UpdatePolicy.kt`
- Test: `app/src/test/java/com/cashquick/ussd/domain/UpdatePolicyTest.kt`

**Interfaces:**
- Produces:
  - `enum class UpdateMode { AUTO_DOWNLOAD, NOTIFY_ONLY }` (with `analyticsValue`)
  - `enum class UpdatePhase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY_TO_INSTALL, ERROR }`
  - `data class UpdateManifest(val versionCode: Int, val versionName: String, val apkUrl: String, val sha256: String, val sizeBytes: Long, val releaseNotesAr: String, val releasedAt: String)`
  - `data class UpdateState(val mode: UpdateMode, val phase: UpdatePhase, val lastCheckedAtMs: Long, val lastNotifiedVersionCode: Int, val remoteManifest: UpdateManifest?, val downloadedVersionCode: Int, val downloadProgressPct: Int, val errorMessage: String?)`
  - `UpdatePolicy.ALLOWED_APK_HOSTS = setOf("fast-cash-dy6.pages.dev")`
  - `UpdatePolicy.AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L`
  - `UpdatePolicy.parseManifest(json: String?): UpdateManifest?`
  - `UpdatePolicy.manifestToJson(manifest: UpdateManifest): String`
  - `UpdatePolicy.isUpdateAvailable(currentVersionCode: Int, manifest: UpdateManifest): Boolean`
  - `UpdatePolicy.shouldAutoCheck(lastCheckedAtMs: Long, nowMs: Long, intervalMs: Long = AUTO_CHECK_INTERVAL_MS): Boolean`
  - `UpdatePolicy.shouldNotify(lastNotifiedVersionCode: Int, targetVersionCode: Int): Boolean`
  - `UpdatePolicy.isExpectedSha256(computedHex: String, expectedHex: String): Boolean`

- [ ] Write `UpdateModels.kt`, `UpdatePolicy.kt`, and `UpdatePolicyTest.kt` covering valid manifest parsing, malformed JSON, non-HTTPS rejection, untrusted host rejection, invalid SHA-256 rejection, version comparison, check throttling, notification dedup, and constant-time SHA-256 match.
- [ ] Run `./gradlew :app:testDebugUnitTest` and verify PASS.

### Task 3: Gradle Config, Signing, Permissions, FileProvider & Gitignore

**Files:**
- Modify: `.gitignore`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/xml/file_provider_paths.xml`

- [ ] Update `.gitignore` with `*.jks`, `*.keystore`, `keystore.properties`.
- [ ] Enable `buildFeatures { buildConfig = true }` in `app/build.gradle.kts`, bump to `versionCode = 2` / `versionName = "1.1.0"`, wire `POSTHOG_API_KEY`, `POSTHOG_HOST`, `UPDATE_MANIFEST_URL` `BuildConfig` fields (with safe public client defaults overridable by Gradle props/env vars), and configure release signing reading from env vars or gitignored `keystore.properties` (falling back to debug only when no release signing config is supplied for local smoke builds).
- [ ] Add `INTERNET`, `POST_NOTIFICATIONS`, `REQUEST_INSTALL_PACKAGES` permissions, internal scoped `FileProvider` (`<cache-path name="updates" path="updates/" />`), and internal `UpdateCheckJobService` (`android:exported="false"`, `BIND_JOB_SERVICE`) to `AndroidManifest.xml`.

### Task 4: Data Stores, PostHogClient & Auto-Update Runtime

**Files:**
- Create: `app/src/main/java/com/cashquick/ussd/data/AnalyticsStore.kt`
- Create: `app/src/main/java/com/cashquick/ussd/data/UpdateStore.kt`
- Create: `app/src/main/java/com/cashquick/ussd/analytics/PostHogClient.kt`
- Create: `app/src/main/java/com/cashquick/ussd/update/UpdateNotifier.kt`
- Create: `app/src/main/java/com/cashquick/ussd/update/UpdateManager.kt`
- Create: `app/src/main/java/com/cashquick/ussd/update/UpdateCheckJobService.kt`

- [ ] Implement `AnalyticsStore` and `PostHogClient` (async single-thread flush, HTTP 2xx clear, 4xx drop, 5xx/IO retain, `flushAsync()`, `track()`, `trackFirstOpenAndUpdateIfNeeded()`).
- [ ] Implement `UpdateStore`, `UpdateNotifier` (API 26+ channel, API 33+ permission check + `SecurityException` catch, immutable explicit `PendingIntent` targeting `MainActivity` with `EXTRA_OPEN_ABOUT_UPDATES`), `UpdateManager` (HTTPS manifest check, mode branching `AUTO_DOWNLOAD` vs `NOTIFY_ONLY`, `.part` download with progress, SHA-256 + `PackageArchiveInfo` packageName/versionCode/signing-cert verification, API 26+ `canRequestPackageInstalls()` check, `FileProvider` install intent, observable state listener on main thread, stale APK cleanup), and `UpdateCheckJobService` (24h periodic job, `setPersisted(false)`).

### Task 5: Vector Icons, Strings, About & Updates Dialog, and MainActivity/Widget Integration

**Files:**
- Create: `app/src/main/res/drawable/ic_info.xml`
- Create: `app/src/main/res/drawable/ic_linkedin.xml`
- Create: `app/src/main/res/drawable/ic_whatsapp.xml`
- Create: `app/src/main/res/drawable/ic_mail.xml`
- Create: `app/src/main/res/drawable/ic_update.xml`
- Create: `app/src/main/res/drawable/bg_badge_dot_red.xml`
- Create: `app/src/main/res/drawable/bg_btn_secondary.xml`
- Create: `app/src/main/res/drawable/bg_update_progress.xml`
- Create: `app/src/main/res/layout/dialog_about_updates.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/layout/activity_main.xml`
- Create: `app/src/main/java/com/cashquick/ussd/ui/AboutUpdatesDialog.kt`
- Modify: `app/src/main/java/com/cashquick/ussd/ui/MainActivity.kt`
- Modify: `app/src/main/java/com/cashquick/ussd/integration/WidgetActionActivity.kt`

- [ ] Add crisp 24dp outline vector icons (zero emojis) and Arabic strings for About/Updates UI, developer card, update states, notifications, and runtime permission rationales.
- [ ] Add quiet `btnAbout` + red unread dot `viewUpdateBadge` in `activity_main.xml` top bar.
- [ ] Build `AboutUpdatesDialog` showing version, update status/notes/progress, `AUTO_DOWNLOAD` vs `NOTIFY_ONLY` selector, action button (`فحص التحديثات الآن` / `تحميل وتثبيت` / `تثبيت الآن`), inline notification permission enable row when denied on API 33+, and Developer Card (`معاذ أيمن`, `UI/UX Designer & Developer`, LinkedIn, WhatsApp, Email with safe intent handling & clipboard fallback).
- [ ] Wire `MainActivity`: schedule periodic `UpdateCheckJobService`, check updates (throttled 6h) on resume, show/hide red badge dot, handle `EXTRA_OPEN_ABOUT_UPDATES` in `onCreate` and `onNewIntent`, implement 3-state `POST_NOTIFICATIONS` launcher and `ACTION_MANAGE_UNKNOWN_APP_SOURCES` launcher, and instrument PostHog events (`app_first_open`, `app_updated`, `app_opened`, `transfer_initiated`, `balance_checked`, `ussd_copied`, `favorite_saved`, `favorite_removed`, `developer_link_clicked`).
- [ ] Wire `WidgetActionActivity` to track `transfer_initiated` (`source = "widget"`) and `balance_checked` (`source = "widget"`), triggering best-effort async flush.

### Task 6: Landing Page PostHog Analytics, Update Manifest & Caching Headers

**Files:**
- Modify: `site/index.html`
- Modify: `site/_headers`
- Create: `site/update.json` (generated from built signed release APK in Task 8)

- [ ] Add official non-blocking PostHog JS snippet (US Cloud `https://us.i.posthog.com` + `https://us-assets.i.posthog.com`, token `phc_CffXJY5Ygv2qejKoLAPjYXZRtS8PRvPkp98Kh9txhGvw`) tracking `$pageview`, `apk_download_clicked`, and throttled `widget_demo_interacted` (keeping GeoIP enabled for city insights and leaving `أوفلاين 100% · بدون صلاحيات` completely untouched!).
- [ ] Update header version label to `Android · v1.1.0` once v1.1.0 APK is built.
- [ ] Update `site/_headers` with `no-store, no-cache, must-revalidate` for `/update.json` and `max-age=300` for `/FastCash.apk`.

### Task 7: Permanent Release Keystore & GitHub Actions Release Pipeline

**Files:**
- Create: `.github/workflows/release.yml`
- Local (gitignored): `fastcash-release.jks`, `keystore.properties`

- [ ] Generate permanent release keystore `fastcash-release.jks` locally (strong random password stored in gitignored `keystore.properties`), back up safely, and upload base64 + credentials to GitHub Actions Secrets via `gh secret set`.
- [ ] Write `.github/workflows/release.yml` (triggered on `v*` tags and `workflow_dispatch`) to run tests, decode keystore, build signed R8 release APK, verify signature via `apksigner`, create/update GitHub Release, update `site/FastCash.apk`, `site/update.json`, and `site/index.html`, and push to `main` (triggering Cloudflare Pages auto-deploy).
- [ ] Validate YAML syntax.

### Task 8: Build, Full Verification Audit & Live Smoke Check

- [ ] Run `./gradlew :app:testDebugUnitTest` — verify all unit tests pass.
- [ ] Run `./gradlew :app:assembleRelease` — copy signed release APK to `site/FastCash.apk`, generate exact `site/update.json` (SHA-256 + byte size + `versionCode: 2` + `versionName: "1.1.0"`), update `Android · v1.1.0` in `site/index.html`.
- [ ] Audit release APK: size `< 1.4 MB`, `aapt2 dump permissions` (exact least-privilege set), `apksigner verify` pass, zero Unicode emojis in `app/src/main/res/` and `app/src/main/java/`, `أوفلاين 100% · بدون صلاحيات` preserved verbatim in `site/index.html`.
- [ ] Commit code + push to `origin main`, wait/verify `https://fast-cash-dy6.pages.dev/update.json` serves `200 OK` with `no-store` header and matching SHA-256.
