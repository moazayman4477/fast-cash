# Cash Quick (كاش سريع) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build «كاش سريع» (`com.cashquick.ussd`), an ultra-lightweight, 100% offline native Android utility for generating and dialing Vodafone Cash USSD transfer codes (`*9*7*<number>*<amount>#`) and balance inquiries (`*9*13#`), with smart Egyptian number parsing, live Arabic-to-English numeral conversion, Favorites/Recents persistence, adaptive 4×1/4×2 Home Screen Widget, App Shortcuts, Quick Settings Tile, and WhatsApp Share support.

**Architecture:** Clean two-layer Kotlin Android app using XML Views and built-in `org.json` + `SharedPreferences`. Pure Kotlin domain logic (`DigitNormalizer`, `EgyptianPhoneParser`, `UssdCodeBuilder`, `ContactsStateReducer`) has zero Android framework imports so it is fully unit-tested on the JVM, while thin Android components (`MainActivity`, `ContactsStore`, `QuickTransferWidgetProvider`, `AppShortcutManager`, `QuickTransferTileService`) handle UI, system integrations, and adaptive light/dark styling with generous rounded corners.

**Tech Stack:** Kotlin 2.0.21, Android Gradle Plugin 8.7.3, Gradle 8.11.1, JDK 21, `androidx.core:core-ktx:1.15.0`, `androidx.appcompat:appcompat:1.7.0`, JUnit 4 (`junit:junit:4.13.2`), `org.json:json:20240303` (unit tests only), R8 minification.

## Global Constraints

- **Package ID:** `com.cashquick.ussd`
- **Default App Name:** `كاش سريع` (in `app/src/main/res/values/strings.xml`)
- **SDK Targets:** `minSdk = 23`, `targetSdk = 35`, `compileSdk = 35`
- **Permissions:** ZERO `INTERNET`, ZERO `CALL_PHONE`, ZERO `READ_CONTACTS` in merged `AndroidManifest.xml`; `android:allowBackup="false"`
- **Dependencies:** ONLY `androidx.core:core-ktx` and `androidx.appcompat:appcompat` at runtime (no Material Components, no Compose, no RecyclerView, no Room, no Gson/Moshi)
- **APK Size Target:** `< 2.5 MB` minified release APK
- **Visual Design:** Maximum simplicity, generous rounded corners (`24dp` cards/dialogs/widget, `16dp` inputs/preview/buttons, `999dp` pills) with matched ripple masks, Light (`#F6F6F7`/`#FFFFFF`/`#E60000`) & Dark (`#0F0F12`/`#1A1A1F`/`#FF3B3B`) automatic `DayNight` theming
- **RTL/LTR Rule:** Overall Arabic RTL layout with explicit `android:textDirection="ltr"` on phone input, formatted review badge, amount input, and live USSD code preview
- **Amount Rules:** Any positive integer `>= 1` up to 7 digits (`1..9999999`), NO `< 5 EGP` warning; quick amount pills `100`, `200`, `500`, `1000` replace (never accumulate) the amount
- **Dial URI Rule:** Keep `*` literal and encode `#` only as `%23` (`tel:*9*7*<number>*<amount>%23`, `tel:*9*13%23`)
- **Recents Safety Rule:** Tapping a Recent row fills phone number ONLY; previous amount fills ONLY when explicitly tapping its separate pill button

---

## File Map

| Path | Responsibility |
|---|---|
| `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `.gitignore` | Root Gradle config and repository exclusions |
| `app/build.gradle.kts`, `app/proguard-rules.pro` | Android module build config, R8 shrinking, minimal deps |
| `app/src/main/java/com/cashquick/ussd/domain/DigitNormalizer.kt` | Arabic-Indic/Persian → ASCII digits & bidi/invisible char stripping |
| `app/src/main/java/com/cashquick/ussd/domain/EgyptianPhoneParser.kt` | Direct phone normalization, free-text WhatsApp extraction, carrier & 3-4-4 formatter |
| `app/src/main/java/com/cashquick/ussd/domain/UssdCodeBuilder.kt` | Amount normalization/validation, `*9*7*num*amt#`, `*9*13#`, `%23`-only `tel:` URI |
| `app/src/main/java/com/cashquick/ussd/domain/ContactModels.kt` | `SavedContact`, `ContactsState`, `FavoriteToggleResult` data models |
| `app/src/main/java/com/cashquick/ussd/domain/ContactsStateReducer.kt` | Pure Favorites/Recents operations (dedup, limits, ordering) & `org.json` codec |
| `app/src/main/java/com/cashquick/ussd/data/ContactsStore.kt` | Thin `SharedPreferences` adapter over `ContactsStateReducer` |
| `app/src/main/java/com/cashquick/ussd/ui/DigitInputFilters.kt` | Live `InputFilter`s converting Arabic/Persian numerals without blocking Arabic IMEs |
| `app/src/main/java/com/cashquick/ussd/ui/MainActivity.kt` | Single-screen UI controller, contact picker, clipboard, Share intent, dialer, lists |
| `app/src/main/java/com/cashquick/ussd/integration/QuickTransferWidgetProvider.kt` | Adaptive 4×1 / 4×2 Home Screen `AppWidgetProvider` |
| `app/src/main/java/com/cashquick/ussd/integration/AppShortcutManager.kt` | Dynamic launcher shortcuts synced with top 3 Favorites |
| `app/src/main/java/com/cashquick/ussd/integration/QuickTransferTileService.kt` | API 24+ Quick Settings Tile (with API 34+ `PendingIntent` support) |
| `app/src/main/res/**` | Minimal rounded Light/Dark design system, vector icons, layouts, widget/shortcut XMLs |
| `app/src/test/java/com/cashquick/ussd/domain/*Test.kt` | JVM unit test suites covering 100% of domain logic |

---

### Task 1: Android Toolchain & Gradle Project Scaffold

**Files:**
- Create: `.gitignore`
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle.properties`
- Create: `app/build.gradle.kts`
- Create: `app/proguard-rules.pro`
- Create: `app/src/main/AndroidManifest.xml`
- Create (untracked): `local.properties`
- Create (via `gradle wrapper`): `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`

**Interfaces:**
- Consumes: JDK 21 (`/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home`), Homebrew (`brew`)
- Produces: Working Gradle wrapper (`./gradlew`) + Android SDK 35 (`$HOME/Library/Android/sdk`) configured in `local.properties`, ready to compile Kotlin & run JVM unit tests

- [ ] **Step 1: Install Android command-line tools and Gradle via Homebrew (if not already present), and install Android SDK 35 packages**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
command -v sdkmanager >/dev/null 2>&1 || brew install --cask android-commandlinetools
command -v gradle >/dev/null 2>&1 || brew install gradle
mkdir -p "$HOME/Library/Android/sdk"
yes | sdkmanager --sdk_root="$HOME/Library/Android/sdk" --licenses >/dev/null 2>&1 || true
sdkmanager --sdk_root="$HOME/Library/Android/sdk" "platforms;android-35" "build-tools;35.0.0" "platform-tools"
```
Expected: Exit code 0 and `$HOME/Library/Android/sdk/platforms/android-35` and `build-tools/35.0.0` exist.

- [ ] **Step 2: Create root configuration files (`.gitignore`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `local.properties`)**

Create `.gitignore`:
```gitignore
.gradle/
.idea/
local.properties
*.iml
build/
app/build/
.DS_Store
```

Create `settings.gradle.kts`:
```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "CashQuick"
include(":app")
```

Create `build.gradle.kts`:
```kotlin
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
}
```

Create `gradle.properties`:
```properties
org.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

Create `local.properties` (gitignored, absolute path to `$HOME/Library/Android/sdk`):
```properties
sdk.dir=/Users/user/Library/Android/sdk
```

- [ ] **Step 3: Create `app/build.gradle.kts`, `app/proguard-rules.pro`, and bootstrap `app/src/main/AndroidManifest.xml`**

Create `app/build.gradle.kts`:
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.cashquick.ussd"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cashquick.ussd"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
```

Create `app/proguard-rules.pro`:
```proguard
# No reflection-based serialization libraries are used; default Android R8 optimization rules suffice.
```

Create `app/src/main/AndroidManifest.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
        android:allowBackup="false"
        android:label="كاش سريع"
        android:supportsRtl="true" />

</manifest>
```

- [ ] **Step 4: Generate Gradle wrapper `8.11.1` and verify project sync**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
gradle wrapper --gradle-version 8.11.1
./gradlew :app:tasks --group="verification"
```
Expected: `BUILD SUCCESSFUL` listing `testDebugUnitTest`.

- [ ] **Step 5: Commit**

```bash
git add .gitignore settings.gradle.kts build.gradle.kts gradle.properties gradlew gradlew.bat gradle/ app/build.gradle.kts app/proguard-rules.pro app/src/main/AndroidManifest.xml
git commit -m "chore: scaffold lightweight native Android Kotlin project"
```

---

### Task 2: `DigitNormalizer` & `EgyptianPhoneParser` (TDD)

**Files:**
- Create: `app/src/main/java/com/cashquick/ussd/domain/DigitNormalizer.kt`
- Create: `app/src/main/java/com/cashquick/ussd/domain/EgyptianPhoneParser.kt`
- Test: `app/src/test/java/com/cashquick/ussd/domain/DigitNormalizerTest.kt`
- Test: `app/src/test/java/com/cashquick/ussd/domain/EgyptianPhoneParserTest.kt`

**Interfaces:**
- Consumes: Kotlin stdlib only (zero Android imports)
- Produces:
  - `object DigitNormalizer`:
    - `fun toAsciiDigits(input: String): String`
    - `fun digitsOnly(input: String): String`
  - `enum class EgyptianCarrier(val prefix: String)` (`VODAFONE("010")`, `E_AND("011")`, `ORANGE("012")`, `WE("015")`)
  - `sealed class PhoneParseResult`:
    - `object Empty`
    - `data class Valid(val normalized: String, val formatted: String, val carrier: EgyptianCarrier)`
    - `data class Incomplete(val digits: String, val carrierHint: EgyptianCarrier?)`
    - `data class InvalidPrefix(val digits: String)`
    - `data class InvalidLength(val digits: String)`
  - `object EgyptianPhoneParser`:
    - `fun normalizeDirect(raw: String): String`
    - `fun extractFromText(text: String): String?`
    - `fun parse(raw: String): PhoneParseResult`
    - `fun formatForDisplay(normalized11: String): String`
    - `fun carrierForPrefix(digits: String): EgyptianCarrier?`

- [ ] **Step 1: Write failing unit tests for `DigitNormalizer` and `EgyptianPhoneParser`**

Create `app/src/test/java/com/cashquick/ussd/domain/DigitNormalizerTest.kt`:
```kotlin
package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DigitNormalizerTest {

    @Test
    fun convertsArabicIndicDigitsToAscii() {
        assertEquals("01060575945", DigitNormalizer.toAsciiDigits("٠١٠٦٠٥٧٥٩٤٥"))
    }

    @Test
    fun convertsPersianDigitsToAscii() {
        assertEquals("0123456789", DigitNormalizer.toAsciiDigits("۰۱۲۳۴۵۶۷۸۹"))
    }

    @Test
    fun preservesNonDigitCharactersWhileStrippingInvisibleBidiMarks() {
        val raw = "\u200E+٢٠\u00A0١٠ ٦٠٥٧-٥٩٤٥\u200F\u202A\u202C\uFEFF"
        assertEquals("+20 10 6057-5945", DigitNormalizer.toAsciiDigits(raw))
    }

    @Test
    fun digitsOnlyExtractsNormalizedAsciiDigits() {
        assertEquals("201060575945", DigitNormalizer.digitsOnly("+٢٠ 10-٦٠٥٧ 5945"))
    }
}
```

Create `app/src/test/java/com/cashquick/ussd/domain/EgyptianPhoneParserTest.kt`:
```kotlin
package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EgyptianPhoneParserTest {

    @Test
    fun normalizesPlus20WithSpaces() {
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("+20 10 60575945"))
    }

    @Test
    fun normalizesInternationalVariantsAndTypos() {
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("0020 10 6057 5945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("+2001060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("002001060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("201060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("2001060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("1060575945"))
        assertEquals("01112345678", EgyptianPhoneParser.normalizeDirect("+٢٠ ١١ ١٢٣٤ ٥٦٧٨"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("\u200E+20 (0)10-6057-5945\u200F"))
    }

    @Test
    fun extractsNumberFromWhatsAppMessageWithoutMergingAmount() {
        val msg = "حول لي 500 جنيه على +20 10 60575945 شكراً"
        assertEquals("01060575945", EgyptianPhoneParser.extractFromText(msg))
    }

    @Test
    fun extractsArabicNumeralPhoneFromMultiLineMessage() {
        val msg = "المبلغ 200\nرقم المحفظة: ٠١٢ ٣٤٥٦ ٧٨٩٠"
        assertEquals("01234567890", EgyptianPhoneParser.extractFromText(msg))
    }

    @Test
    fun extractsTenDigitPhoneWithoutLeadingZeroFromMessage() {
        val msg = "ابعت على 15 1234 5678"
        assertEquals("01512345678", EgyptianPhoneParser.extractFromText(msg))
    }

    @Test
    fun returnsNullWhenMessageHasNoEgyptianMobileNumber() {
        assertNull(EgyptianPhoneParser.extractFromText("حول لي 500 جنيه دلوقتي"))
        assertNull(EgyptianPhoneParser.extractFromText("رقم الطلب 123456789012345"))
        assertNull(EgyptianPhoneParser.extractFromText("رقم خاطئ 01312345678"))
    }

    @Test
    fun parsesAllFourEgyptianCarriersAndFormats344() {
        assertEquals(
            PhoneParseResult.Valid("01060575945", "010 6057 5945", EgyptianCarrier.VODAFONE),
            EgyptianPhoneParser.parse("+20 10 60575945")
        )
        assertEquals(
            PhoneParseResult.Valid("01112345678", "011 1234 5678", EgyptianCarrier.E_AND),
            EgyptianPhoneParser.parse("01112345678")
        )
        assertEquals(
            PhoneParseResult.Valid("01212345678", "012 1234 5678", EgyptianCarrier.ORANGE),
            EgyptianPhoneParser.parse("01212345678")
        )
        assertEquals(
            PhoneParseResult.Valid("01512345678", "015 1234 5678", EgyptianCarrier.WE),
            EgyptianPhoneParser.parse("01512345678")
        )
    }

    @Test
    fun reportsEmptyIncompleteInvalidPrefixAndInvalidLength() {
        assertEquals(PhoneParseResult.Empty, EgyptianPhoneParser.parse("   "))
        assertEquals(
            PhoneParseResult.Incomplete("01", null),
            EgyptianPhoneParser.parse("01")
        )
        assertEquals(
            PhoneParseResult.Incomplete("010605", EgyptianCarrier.VODAFONE),
            EgyptianPhoneParser.parse("010605")
        )
        assertEquals(
            PhoneParseResult.InvalidPrefix("01360575945"),
            EgyptianPhoneParser.parse("01360575945")
        )
        assertEquals(
            PhoneParseResult.InvalidPrefix("0223456789"),
            EgyptianPhoneParser.parse("0223456789")
        )
        assertEquals(
            PhoneParseResult.InvalidLength("010605759459"),
            EgyptianPhoneParser.parse("010605759459")
        )
    }
}
```

- [ ] **Step 2: Run tests to confirm they fail before implementation**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest --tests "com.cashquick.ussd.domain.DigitNormalizerTest" --tests "com.cashquick.ussd.domain.EgyptianPhoneParserTest"
```
Expected: FAIL with unresolved reference to `DigitNormalizer` and `EgyptianPhoneParser`.

- [ ] **Step 3: Implement `DigitNormalizer.kt` and `EgyptianPhoneParser.kt`**

Create `app/src/main/java/com/cashquick/ussd/domain/DigitNormalizer.kt`:
```kotlin
package com.cashquick.ussd.domain

object DigitNormalizer {

    private val invisibleChars = setOf(
        '\u200B', '\u200C', '\u200D',
        '\u200E', '\u200F',
        '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069',
        '\uFEFF'
    )

    fun toAsciiDigits(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - '\u0660'.code)).toChar())
                ch in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - '\u06F0'.code)).toChar())
                ch == '\u00A0' -> sb.append(' ')
                ch in invisibleChars -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun digitsOnly(input: String): String {
        val ascii = toAsciiDigits(input)
        val sb = StringBuilder(ascii.length)
        for (ch in ascii) {
            if (ch in '0'..'9') sb.append(ch)
        }
        return sb.toString()
    }
}
```

Create `app/src/main/java/com/cashquick/ussd/domain/EgyptianPhoneParser.kt`:
```kotlin
package com.cashquick.ussd.domain

enum class EgyptianCarrier(val prefix: String) {
    VODAFONE("010"),
    E_AND("011"),
    ORANGE("012"),
    WE("015")
}

sealed class PhoneParseResult {
    data object Empty : PhoneParseResult()
    data class Valid(
        val normalized: String,
        val formatted: String,
        val carrier: EgyptianCarrier
    ) : PhoneParseResult()

    data class Incomplete(
        val digits: String,
        val carrierHint: EgyptianCarrier?
    ) : PhoneParseResult()

    data class InvalidPrefix(val digits: String) : PhoneParseResult()
    data class InvalidLength(val digits: String) : PhoneParseResult()
}

object EgyptianPhoneParser {

    private val separatorRegex = Regex("""[\s.\-()/]+""")

    private val extractRegex = Regex(
        """(?<!\d)(?:(?:\+|00)[ \t.\-()]*20[ \t.\-()]*0?|20[ \t.\-()]*0?|0)?[ \t.\-()]*1[ \t.\-()]*[0125](?:[ \t.\-()]*\d){8}(?!\d)"""
    )

    fun normalizeDirect(raw: String): String {
        val ascii = DigitNormalizer.toAsciiDigits(raw)
        val stripped = separatorRegex.replace(ascii, "")
        if (stripped.isEmpty()) return ""

        val afterCountry = when {
            stripped.startsWith("+200") -> "0" + stripped.substring(4)
            stripped.startsWith("+20") -> "0" + stripped.substring(3)
            stripped.startsWith("00200") -> "0" + stripped.substring(5)
            stripped.startsWith("0020") -> "0" + stripped.substring(4)
            else -> stripped
        }

        val digits = DigitNormalizer.digitsOnly(afterCountry)
        return when {
            digits.length == 13 && digits.startsWith("2001") && isValidThirdDigit(digits[4]) ->
                digits.substring(2)
            digits.length == 12 && digits.startsWith("201") && isValidThirdDigit(digits[3]) ->
                "0" + digits.substring(2)
            digits.length == 10 && digits.startsWith("1") && isValidThirdDigit(digits[1]) ->
                "0$digits"
            else -> digits
        }
    }

    fun extractFromText(text: String): String? {
        val ascii = DigitNormalizer.toAsciiDigits(text)
        val match = extractRegex.find(ascii) ?: return null
        val normalized = normalizeDirect(match.value)
        return if (parse(normalized) is PhoneParseResult.Valid) normalized else null
    }

    fun parse(raw: String): PhoneParseResult {
        val digits = normalizeDirect(raw)
        if (digits.isEmpty()) return PhoneParseResult.Empty

        if (!isValidPartialPrefix(digits)) {
            return PhoneParseResult.InvalidPrefix(digits)
        }

        val carrier = carrierForPrefix(digits)
        return when {
            digits.length < 11 -> PhoneParseResult.Incomplete(digits, carrier)
            digits.length > 11 -> PhoneParseResult.InvalidLength(digits)
            carrier != null -> PhoneParseResult.Valid(
                normalized = digits,
                formatted = formatForDisplay(digits),
                carrier = carrier
            )
            else -> PhoneParseResult.InvalidPrefix(digits)
        }
    }

    fun formatForDisplay(normalized11: String): String {
        if (normalized11.length != 11) return normalized11
        return "${normalized11.substring(0, 3)} ${normalized11.substring(3, 7)} ${normalized11.substring(7, 11)}"
    }

    fun carrierForPrefix(digits: String): EgyptianCarrier? {
        if (digits.length < 3) return null
        val prefix = digits.substring(0, 3)
        return EgyptianCarrier.entries.firstOrNull { it.prefix == prefix }
    }

    private fun isValidPartialPrefix(digits: String): Boolean = when (digits.length) {
        1 -> digits == "0"
        2 -> digits == "01"
        else -> carrierForPrefix(digits) != null
    }

    private fun isValidThirdDigit(ch: Char): Boolean = ch == '0' || ch == '1' || ch == '2' || ch == '5'
}
```

- [ ] **Step 4: Run unit tests to confirm all pass**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest --tests "com.cashquick.ussd.domain.DigitNormalizerTest" --tests "com.cashquick.ussd.domain.EgyptianPhoneParserTest"
```
Expected: `BUILD SUCCESSFUL`, all tests PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/cashquick/ussd/domain/DigitNormalizer.kt app/src/main/java/com/cashquick/ussd/domain/EgyptianPhoneParser.kt app/src/test/java/com/cashquick/ussd/domain/DigitNormalizerTest.kt app/src/test/java/com/cashquick/ussd/domain/EgyptianPhoneParserTest.kt
git commit -m "feat: add DigitNormalizer and smart EgyptianPhoneParser with unit tests"
```

---

### Task 3: `UssdCodeBuilder` (TDD)

**Files:**
- Create: `app/src/main/java/com/cashquick/ussd/domain/UssdCodeBuilder.kt`
- Test: `app/src/test/java/com/cashquick/ussd/domain/UssdCodeBuilderTest.kt`

**Interfaces:**
- Consumes: `DigitNormalizer.digitsOnly(String)`
- Produces:
  - `sealed class AmountResult`:
    - `object Empty`
    - `object InvalidZero`
    - `data class Valid(val normalized: String)`
  - `object UssdCodeBuilder`:
    - `const val MAX_AMOUNT_DIGITS = 7`
    - `fun normalizeAmount(raw: String): String`
    - `fun validateAmount(raw: String): AmountResult`
    - `fun buildTransferCode(normalizedPhone: String, normalizedAmount: String): String`
    - `fun buildPreviewCode(phoneDigits: String, amountDigits: String): String`
    - `fun buildBalanceCode(): String`
    - `fun toDialUriString(ussdCode: String): String`

- [ ] **Step 1: Write failing unit tests for `UssdCodeBuilder`**

Create `app/src/test/java/com/cashquick/ussd/domain/UssdCodeBuilderTest.kt`:
```kotlin
package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UssdCodeBuilderTest {

    @Test
    fun acceptsSmallPositiveAmountsIncludingOnePoundWithoutRestriction() {
        assertEquals(AmountResult.Valid("1"), UssdCodeBuilder.validateAmount("1"))
        assertEquals(AmountResult.Valid("3"), UssdCodeBuilder.validateAmount("٣"))
    }

    @Test
    fun convertsArabicAndPersianDigitsAndStripsLeadingZeros() {
        assertEquals(AmountResult.Valid("50"), UssdCodeBuilder.validateAmount("٠٠٥٠"))
        assertEquals(AmountResult.Valid("1000"), UssdCodeBuilder.validateAmount("۱۰۰۰"))
    }

    @Test
    fun rejectsEmptyAndZeroAmounts() {
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount(""))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount("   "))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("0"))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("٠٠٠"))
    }

    @Test
    fun capsAmountAtMaxDigits() {
        assertEquals("1234567", UssdCodeBuilder.normalizeAmount("123456789"))
    }

    @Test
    fun buildsExactTransferAndBalanceCodes() {
        assertEquals(
            "*9*7*01060575945*250#",
            UssdCodeBuilder.buildTransferCode("01060575945", "250")
        )
        assertEquals("*9*13#", UssdCodeBuilder.buildBalanceCode())
    }

    @Test
    fun buildsReadableLivePreviewCode() {
        assertEquals(
            "*9*7*-----------*---#",
            UssdCodeBuilder.buildPreviewCode("", "")
        )
        assertEquals(
            "*9*7*01060575945*---#",
            UssdCodeBuilder.buildPreviewCode("01060575945", "")
        )
        assertEquals(
            "*9*7*01060575945*500#",
            UssdCodeBuilder.buildPreviewCode("01060575945", "500")
        )
    }

    @Test
    fun encodesOnlyHashInDialUriAndKeepsAsteriskLiteral() {
        val transferUri = UssdCodeBuilder.toDialUriString("*9*7*01060575945*100#")
        assertEquals("tel:*9*7*01060575945*100%23", transferUri)
        assertFalse(transferUri.contains("%2A"))

        val balanceUri = UssdCodeBuilder.toDialUriString("*9*13#")
        assertEquals("tel:*9*13%23", balanceUri)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest --tests "com.cashquick.ussd.domain.UssdCodeBuilderTest"
```
Expected: FAIL with unresolved reference to `UssdCodeBuilder`.

- [ ] **Step 3: Implement `UssdCodeBuilder.kt`**

Create `app/src/main/java/com/cashquick/ussd/domain/UssdCodeBuilder.kt`:
```kotlin
package com.cashquick.ussd.domain

sealed class AmountResult {
    data object Empty : AmountResult()
    data object InvalidZero : AmountResult()
    data class Valid(val normalized: String) : AmountResult()
}

object UssdCodeBuilder {

    const val MAX_AMOUNT_DIGITS = 7
    private const val TRANSFER_PREFIX = "*9*7*"
    private const val BALANCE_CODE = "*9*13#"

    fun normalizeAmount(raw: String): String {
        val digits = DigitNormalizer.digitsOnly(raw)
        if (digits.isEmpty()) return ""
        val trimmed = digits.trimStart('0')
        if (trimmed.isEmpty()) return "0"
        return trimmed.take(MAX_AMOUNT_DIGITS)
    }

    fun validateAmount(raw: String): AmountResult {
        val normalized = normalizeAmount(raw)
        return when {
            normalized.isEmpty() -> AmountResult.Empty
            normalized == "0" -> AmountResult.InvalidZero
            else -> AmountResult.Valid(normalized)
        }
    }

    fun buildTransferCode(normalizedPhone: String, normalizedAmount: String): String =
        "$TRANSFER_PREFIX$normalizedPhone*$normalizedAmount#"

    fun buildPreviewCode(phoneDigits: String, amountDigits: String): String {
        val phonePart = phoneDigits.ifEmpty { "-----------" }
        val amountPart = amountDigits.ifEmpty { "---" }
        return "$TRANSFER_PREFIX$phonePart*$amountPart#"
    }

    fun buildBalanceCode(): String = BALANCE_CODE

    fun toDialUriString(ussdCode: String): String =
        "tel:" + ussdCode.replace("#", "%23")
}
```

- [ ] **Step 4: Run tests to verify all pass**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest --tests "com.cashquick.ussd.domain.UssdCodeBuilderTest"
```
Expected: `BUILD SUCCESSFUL`, all tests PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/cashquick/ussd/domain/UssdCodeBuilder.kt app/src/test/java/com/cashquick/ussd/domain/UssdCodeBuilderTest.kt
git commit -m "feat: add UssdCodeBuilder with amount validation and dial URI encoding"
```

---

### Task 4: `ContactModels`, `ContactsStateReducer`, and `ContactsStore` (TDD)

**Files:**
- Create: `app/src/main/java/com/cashquick/ussd/domain/ContactModels.kt`
- Create: `app/src/main/java/com/cashquick/ussd/domain/ContactsStateReducer.kt`
- Create: `app/src/main/java/com/cashquick/ussd/data/ContactsStore.kt`
- Test: `app/src/test/java/com/cashquick/ussd/domain/ContactsStateReducerTest.kt`

**Interfaces:**
- Consumes: `EgyptianPhoneParser.normalizeDirect(String)`, `org.json.JSONObject`, `org.json.JSONArray`
- Produces:
  - `data class SavedContact(val number: String, val label: String = "", val lastAmount: String? = null, val lastUsedAt: Long = 0L)`
  - `data class ContactsState(val favorites: List<SavedContact> = emptyList(), val recents: List<SavedContact> = emptyList())`
  - `sealed class FavoriteActionResult`:
    - `data class Updated(val state: ContactsState, val isNowFavorite: Boolean)`
    - `data object LimitReached`
  - `object ContactsStateReducer`:
    - `const val MAX_FAVORITES = 20`
    - `const val MAX_RECENTS = 10`
    - `fun recordTransfer(state: ContactsState, rawNumber: String, label: String, amount: String, nowMs: Long): ContactsState`
    - `fun saveFavorite(state: ContactsState, rawNumber: String, label: String): FavoriteActionResult`
    - `fun removeFavorite(state: ContactsState, rawNumber: String): ContactsState`
    - `fun clearRecents(state: ContactsState): ContactsState`
    - `fun isFavorite(state: ContactsState, rawNumber: String): Boolean`
    - `fun findLabel(state: ContactsState, rawNumber: String): String`
    - `fun toJson(state: ContactsState): String`
    - `fun fromJson(json: String?): ContactsState`
  - `class ContactsStore(context: Context)`:
    - `fun load(): ContactsState`
    - `fun recordTransfer(number: String, label: String, amount: String, nowMs: Long = System.currentTimeMillis()): ContactsState`
    - `fun saveFavorite(number: String, label: String): FavoriteActionResult`
    - `fun removeFavorite(number: String): ContactsState`
    - `fun clearRecents(): ContactsState`

- [ ] **Step 1: Write failing unit tests for `ContactsStateReducer`**

Create `app/src/test/java/com/cashquick/ussd/domain/ContactsStateReducerTest.kt`:
```kotlin
package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsStateReducerTest {

    @Test
    fun recordsTransferDeduplicatingAcrossFormatsAndOrderingNewestFirst() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "+20 10 60575945", "أحمد", "100", 1000L)
        state = ContactsStateReducer.recordTransfer(state, "01112345678", "", "200", 2000L)
        state = ContactsStateReducer.recordTransfer(state, "01060575945", "", "500", 3000L)

        assertEquals(2, state.recents.size)
        assertEquals("01060575945", state.recents[0].number)
        assertEquals("أحمد", state.recents[0].label)
        assertEquals("500", state.recents[0].lastAmount)
        assertEquals("01112345678", state.recents[1].number)
    }

    @Test
    fun capsRecentsAtTenEntries() {
        var state = ContactsState()
        for (i in 1..15) {
            val number = "010000000" + i.toString().padStart(2, '0')
            state = ContactsStateReducer.recordTransfer(state, number, "شخص $i", "${i * 10}", i.toLong())
        }
        assertEquals(ContactsStateReducer.MAX_RECENTS, state.recents.size)
        assertEquals("01000000015", state.recents.first().number)
        assertEquals("01000000006", state.recents.last().number)
    }

    @Test
    fun preservesFavoritesInsertionOrderForStableWidgetSlotsAndEnforcesMaxTwenty() {
        var state = ContactsState()
        for (i in 1..20) {
            val number = "010100000" + i.toString().padStart(2, '0')
            val res = ContactsStateReducer.saveFavorite(state, number, "اسم $i")
            assertTrue(res is FavoriteActionResult.Updated)
            state = (res as FavoriteActionResult.Updated).state
        }

        assertEquals(20, state.favorites.size)
        assertEquals("01010000001", state.favorites.first().number)
        assertEquals("01010000020", state.favorites.last().number)

        val overflow = ContactsStateReducer.saveFavorite(state, "01099999999", "إضافي")
        assertEquals(FavoriteActionResult.LimitReached, overflow)

        val renamed = ContactsStateReducer.saveFavorite(state, "01010000001", "تعديل")
        assertTrue(renamed is FavoriteActionResult.Updated)
        assertEquals("تعديل", (renamed as FavoriteActionResult.Updated).state.favorites.first().label)
    }

    @Test
    fun removingFavoriteKeepsRecentIntact() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "01060575945", "أحمد", "150", 100L)
        state = (ContactsStateReducer.saveFavorite(state, "01060575945", "أحمد") as FavoriteActionResult.Updated).state
        assertTrue(ContactsStateReducer.isFavorite(state, "+20 10 60575945"))

        state = ContactsStateReducer.removeFavorite(state, "01060575945")
        assertFalse(ContactsStateReducer.isFavorite(state, "01060575945"))
        assertEquals(1, state.recents.size)
    }

    @Test
    fun jsonRoundTripAndMalformedJsonRecovery() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "01060575945", "الإيجار", "1000", 555L)
        state = (ContactsStateReducer.saveFavorite(state, "01060575945", "الإيجار") as FavoriteActionResult.Updated).state
        state = (ContactsStateReducer.saveFavorite(state, "01512345678", "") as FavoriteActionResult.Updated).state

        val json = ContactsStateReducer.toJson(state)
        val restored = ContactsStateReducer.fromJson(json)
        assertEquals(state, restored)

        assertEquals(ContactsState(), ContactsStateReducer.fromJson(null))
        assertEquals(ContactsState(), ContactsStateReducer.fromJson("{broken json"))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest --tests "com.cashquick.ussd.domain.ContactsStateReducerTest"
```
Expected: FAIL with unresolved reference to `ContactsState` and `ContactsStateReducer`.

- [ ] **Step 3: Implement `ContactModels.kt`, `ContactsStateReducer.kt`, and `ContactsStore.kt`**

Create `app/src/main/java/com/cashquick/ussd/domain/ContactModels.kt`:
```kotlin
package com.cashquick.ussd.domain

data class SavedContact(
    val number: String,
    val label: String = "",
    val lastAmount: String? = null,
    val lastUsedAt: Long = 0L
)

data class ContactsState(
    val favorites: List<SavedContact> = emptyList(),
    val recents: List<SavedContact> = emptyList()
)

sealed class FavoriteActionResult {
    data class Updated(val state: ContactsState, val isNowFavorite: Boolean) : FavoriteActionResult()
    data object LimitReached : FavoriteActionResult()
}
```

Create `app/src/main/java/com/cashquick/ussd/domain/ContactsStateReducer.kt`:
```kotlin
package com.cashquick.ussd.domain

import org.json.JSONArray
import org.json.JSONObject

object ContactsStateReducer {

    const val MAX_FAVORITES = 20
    const val MAX_RECENTS = 10

    fun recordTransfer(
        state: ContactsState,
        rawNumber: String,
        label: String,
        amount: String,
        nowMs: Long
    ): ContactsState {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        if (number.length != 11) return state

        val resolvedLabel = label.trim().ifEmpty { findLabel(state, number) }
        val entry = SavedContact(
            number = number,
            label = resolvedLabel,
            lastAmount = amount.trim().ifEmpty { null },
            lastUsedAt = nowMs
        )
        val updatedRecents = (listOf(entry) + state.recents.filterNot { it.number == number })
            .take(MAX_RECENTS)

        val updatedFavorites = if (resolvedLabel.isNotEmpty()) {
            state.favorites.map { fav ->
                if (fav.number == number && fav.label.isEmpty()) fav.copy(label = resolvedLabel) else fav
            }
        } else {
            state.favorites
        }

        return state.copy(favorites = updatedFavorites, recents = updatedRecents)
    }

    fun saveFavorite(
        state: ContactsState,
        rawNumber: String,
        label: String
    ): FavoriteActionResult {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        if (number.length != 11) return FavoriteActionResult.Updated(state, isNowFavorite = false)

        val cleanLabel = label.trim()
        val existingIndex = state.favorites.indexOfFirst { it.number == number }
        val updatedFavorites = if (existingIndex >= 0) {
            state.favorites.toMutableList().apply {
                this[existingIndex] = this[existingIndex].copy(label = cleanLabel)
            }
        } else {
            if (state.favorites.size >= MAX_FAVORITES) {
                return FavoriteActionResult.LimitReached
            }
            state.favorites + SavedContact(number = number, label = cleanLabel)
        }

        val updatedRecents = if (cleanLabel.isNotEmpty()) {
            state.recents.map { rec ->
                if (rec.number == number) rec.copy(label = cleanLabel) else rec
            }
        } else {
            state.recents
        }

        return FavoriteActionResult.Updated(
            state = state.copy(favorites = updatedFavorites, recents = updatedRecents),
            isNowFavorite = true
        )
    }

    fun removeFavorite(state: ContactsState, rawNumber: String): ContactsState {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        return state.copy(favorites = state.favorites.filterNot { it.number == number })
    }

    fun clearRecents(state: ContactsState): ContactsState = state.copy(recents = emptyList())

    fun isFavorite(state: ContactsState, rawNumber: String): Boolean {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        return state.favorites.any { it.number == number }
    }

    fun findLabel(state: ContactsState, rawNumber: String): String {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        val favLabel = state.favorites.firstOrNull { it.number == number }?.label.orEmpty()
        if (favLabel.isNotEmpty()) return favLabel
        return state.recents.firstOrNull { it.number == number }?.label.orEmpty()
    }

    fun toJson(state: ContactsState): String {
        val root = JSONObject()
        root.put("favorites", encodeList(state.favorites))
        root.put("recents", encodeList(state.recents))
        return root.toString()
    }

    fun fromJson(json: String?): ContactsState {
        if (json.isNullOrBlank()) return ContactsState()
        return try {
            val root = JSONObject(json)
            ContactsState(
                favorites = decodeList(root.optJSONArray("favorites")).take(MAX_FAVORITES),
                recents = decodeList(root.optJSONArray("recents")).take(MAX_RECENTS)
            )
        } catch (_: Exception) {
            ContactsState()
        }
    }

    private fun encodeList(items: List<SavedContact>): JSONArray {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject()
            obj.put("number", item.number)
            if (item.label.isNotEmpty()) obj.put("label", item.label)
            if (item.lastAmount != null) obj.put("lastAmount", item.lastAmount)
            if (item.lastUsedAt != 0L) obj.put("lastUsedAt", item.lastUsedAt)
            arr.put(obj)
        }
        return arr
    }

    private fun decodeList(arr: JSONArray?): List<SavedContact> {
        if (arr == null) return emptyList()
        val list = ArrayList<SavedContact>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val number = obj.optString("number", "").trim()
            if (number.length != 11) continue
            val label = if (obj.isNull("label")) "" else obj.optString("label", "")
            val lastAmount = if (obj.isNull("lastAmount")) null else obj.optString("lastAmount", "").ifBlank { null }
            val lastUsedAt = obj.optLong("lastUsedAt", 0L)
            list.add(SavedContact(number, label, lastAmount, lastUsedAt))
        }
        return list
    }
}
```

Create `app/src/main/java/com/cashquick/ussd/data/ContactsStore.kt`:
```kotlin
package com.cashquick.ussd.data

import android.content.Context
import com.cashquick.ussd.domain.ContactsState
import com.cashquick.ussd.domain.ContactsStateReducer
import com.cashquick.ussd.domain.FavoriteActionResult

class ContactsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ContactsState = ContactsStateReducer.fromJson(prefs.getString(KEY_STATE, null))

    fun recordTransfer(
        number: String,
        label: String,
        amount: String,
        nowMs: Long = System.currentTimeMillis()
    ): ContactsState {
        val next = ContactsStateReducer.recordTransfer(load(), number, label, amount, nowMs)
        persist(next)
        return next
    }

    fun saveFavorite(number: String, label: String): FavoriteActionResult {
        val result = ContactsStateReducer.saveFavorite(load(), number, label)
        if (result is FavoriteActionResult.Updated) {
            persist(result.state)
        }
        return result
    }

    fun removeFavorite(number: String): ContactsState {
        val next = ContactsStateReducer.removeFavorite(load(), number)
        persist(next)
        return next
    }

    fun clearRecents(): ContactsState {
        val next = ContactsStateReducer.clearRecents(load())
        persist(next)
        return next
    }

    private fun persist(state: ContactsState) {
        prefs.edit().putString(KEY_STATE, ContactsStateReducer.toJson(state)).apply()
    }

    companion object {
        private const val PREFS_NAME = "cash_quick_store"
        private const val KEY_STATE = "contacts_state_v1"
    }
}
```

- [ ] **Step 4: Run tests to confirm all pass**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest --tests "com.cashquick.ussd.domain.ContactsStateReducerTest"
```
Expected: `BUILD SUCCESSFUL`, all tests PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/cashquick/ussd/domain/ContactModels.kt app/src/main/java/com/cashquick/ussd/domain/ContactsStateReducer.kt app/src/main/java/com/cashquick/ussd/data/ContactsStore.kt app/src/test/java/com/cashquick/ussd/domain/ContactsStateReducerTest.kt
git commit -m "feat: add ContactsStore and JSON-backed ContactsStateReducer"
```

---

### Task 5: Minimal Rounded Design System, Themes, Vector Icons & Launcher Icons

**Files:**
- Create: `app/src/main/res/values/colors.xml`
- Create: `app/src/main/res/values-night/colors.xml`
- Create: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/res/values/themes.xml`
- Create: `app/src/main/res/values-night/themes.xml`
- Create: `app/src/main/res/drawable/bg_card.xml`
- Create: `app/src/main/res/drawable/bg_dialog.xml`
- Create: `app/src/main/res/drawable/bg_row_ripple.xml`
- Create: `app/src/main/res/drawable/bg_input.xml`
- Create: `app/src/main/res/drawable/bg_preview.xml`
- Create: `app/src/main/res/drawable/bg_btn_primary.xml`
- Create: `app/src/main/res/drawable/bg_btn_secondary.xml`
- Create: `app/src/main/res/drawable/bg_pill.xml`
- Create: `app/src/main/res/drawable/bg_pill_selected.xml`
- Create: `app/src/main/res/drawable/bg_badge_vodafone.xml`
- Create: `app/src/main/res/drawable/bg_badge_other.xml`
- Create: `app/src/main/res/drawable/bg_icon_circle.xml`
- Create: `app/src/main/res/drawable/bg_widget.xml`
- Create: `app/src/main/res/drawable/bg_widget_btn_primary.xml`
- Create: `app/src/main/res/drawable/bg_widget_chip.xml`
- Create: `app/src/main/res/drawable/ic_star_outline.xml`
- Create: `app/src/main/res/drawable/ic_star_filled.xml`
- Create: `app/src/main/res/drawable/ic_paste.xml`
- Create: `app/src/main/res/drawable/ic_contacts.xml`
- Create: `app/src/main/res/drawable/ic_copy.xml`
- Create: `app/src/main/res/drawable/ic_dial.xml`
- Create: `app/src/main/res/drawable/ic_clear.xml`
- Create: `app/src/main/res/drawable/ic_quick_tile.xml`
- Create: `app/src/main/res/drawable/ic_launcher_foreground.xml`
- Create: `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- Create: `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- Create: `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` and `ic_launcher_round.png`

**Interfaces:**
- Consumes: Design tokens from `docs/superpowers/specs/2026-12-29-vodafone-cash-quick-transfer-design.md`
- Produces: Complete Light/Dark color tokens, Arabic strings, `Theme.CashQuick`, matched-radius ripple drawables (`24dp`, `16dp`, `999dp`), vector icons, and API 23–35 launcher icons

- [ ] **Step 1: Create Light & Dark `colors.xml`, `strings.xml`, and `themes.xml`**

Create `app/src/main/res/values/colors.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="canvas_bg">#F6F6F7</color>
    <color name="surface_card">#FFFFFF</color>
    <color name="surface_input">#F4F5F7</color>
    <color name="surface_preview">#FFF5F5</color>
    <color name="stroke_subtle">#EBECEF</color>
    <color name="stroke_input">#E2E4E9</color>

    <color name="brand_red">#E60000</color>
    <color name="brand_red_pressed">#C40000</color>
    <color name="brand_red_soft">#FFF0F0</color>
    <color name="brand_red_soft_stroke">#FFD6D6</color>

    <color name="text_primary">#18181B</color>
    <color name="text_secondary">#6B7280</color>
    <color name="text_hint">#9CA3AF</color>
    <color name="text_on_primary">#FFFFFF</color>

    <color name="badge_other_bg">#EEF2FF</color>
    <color name="badge_other_text">#3730A3</color>
    <color name="error_text">#DC2626</color>
    <color name="star_active">#F59E0B</color>
    <color name="ripple_neutral">#1F000000</color>
    <color name="ripple_on_primary">#33FFFFFF</color>

    <color name="launcher_bg">#E60000</color>
</resources>
```

Create `app/src/main/res/values-night/colors.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="canvas_bg">#0F0F12</color>
    <color name="surface_card">#1A1A1F</color>
    <color name="surface_input">#24242B</color>
    <color name="surface_preview">#261416</color>
    <color name="stroke_subtle">#2A2A32</color>
    <color name="stroke_input">#34343F</color>

    <color name="brand_red">#FF3B3B</color>
    <color name="brand_red_pressed">#E02828</color>
    <color name="brand_red_soft">#2D1416</color>
    <color name="brand_red_soft_stroke">#542226</color>

    <color name="text_primary">#F4F4F6</color>
    <color name="text_secondary">#9CA3AF</color>
    <color name="text_hint">#6B7280</color>
    <color name="text_on_primary">#FFFFFF</color>

    <color name="badge_other_bg">#1E233A</color>
    <color name="badge_other_text">#A5B4FC</color>
    <color name="error_text">#F87171</color>
    <color name="star_active">#FBBF24</color>
    <color name="ripple_neutral">#29FFFFFF</color>
    <color name="ripple_on_primary">#33FFFFFF</color>

    <color name="launcher_bg">#E60000</color>
</resources>
```

Create `app/src/main/res/values/strings.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">كاش سريع</string>
    <string name="share_label">تحويل كاش سريع</string>
    <string name="tile_label">كاش سريع</string>
    <string name="widget_description">تحويل سريع ومفضلات فودافون كاش</string>

    <string name="btn_balance">الرصيد</string>
    <string name="label_phone">رقم المحفظة</string>
    <string name="hint_phone">010 0000 0000</string>
    <string name="btn_paste">لصق</string>
    <string name="btn_contacts">جهات الاتصال</string>
    <string name="cd_clear">مسح الرقم</string>
    <string name="cd_favorite">إضافة أو إزالة من المفضلة</string>

    <string name="label_amount">المبلغ (جنيه)</string>
    <string name="hint_amount">اكتب المبلغ</string>
    <string name="amount_100">100</string>
    <string name="amount_200">200</string>
    <string name="amount_500">500</string>
    <string name="amount_1000">1000</string>
    <string name="amount_pill_format">%1$s ج</string>

    <string name="label_code_preview">الكود الجاهز</string>
    <string name="btn_transfer">تحويل الآن</string>
    <string name="btn_copy">نسخ الكود</string>

    <string name="section_favorites">المفضلة</string>
    <string name="section_recents">الأخيرة</string>
    <string name="btn_clear_all">مسح الكل</string>
    <string name="empty_favorites">اضغط النجمة بجانب أي رقم لحفظه هنا وفي الويدجت</string>
    <string name="empty_recents">ستظهر آخر أرقام حوّلت لها هنا</string>

    <string name="carrier_vodafone">فودافون</string>
    <string name="carrier_e_and">إي آند (اتصالات)</string>
    <string name="carrier_orange">أورانج</string>
    <string name="carrier_we">وي (WE)</string>
    <string name="note_other_wallet">محفظة شبكة أخرى</string>
    <string name="phone_counter_format">%1$d / 11 رقم</string>

    <string name="err_phone_empty">أدخل رقم المحفظة أولاً</string>
    <string name="err_phone_prefix">رقم مصري غير صحيح (يجب أن يبدأ بـ 010 أو 011 أو 012 أو 015)</string>
    <string name="err_phone_length">الرقم يجب أن يتكون من 11 رقماً</string>
    <string name="err_amount_empty">أدخل المبلغ أولاً</string>
    <string name="err_amount_zero">يجب أن يكون المبلغ 1 جنيه على الأقل</string>

    <string name="toast_copied">تم نسخ الكود: %1$s</string>
    <string name="toast_no_dialer_copied">لم يُعثر على تطبيق الهاتف؛ تم نسخ الكود للحافظة</string>
    <string name="toast_no_contacts_app">لم يُعثر على تطبيق جهات الاتصال</string>
    <string name="toast_clipboard_empty">الحافظة فارغة</string>
    <string name="toast_no_number_in_clipboard">لم يُعثر على رقم مصري في الحافظة</string>
    <string name="toast_no_number_in_share">لم يُعثر على رقم مصري في النص المشارك</string>
    <string name="toast_favorite_saved">تم الحفظ في المفضلة</string>
    <string name="toast_favorite_removed">تمت الإزالة من المفضلة</string>
    <string name="toast_favorite_limit">وصلت للحد الأقصى للمفضلة (20 رقماً)</string>
    <string name="toast_recents_cleared">تم مسح القائمة الأخيرة</string>

    <string name="dialog_favorite_title">حفظ في المفضلة</string>
    <string name="dialog_rename_title">تعديل الاسم</string>
    <string name="dialog_favorite_hint">اسم مختصر (اختياري، مثل: أحمد)</string>
    <string name="dialog_save">حفظ</string>
    <string name="dialog_cancel">إلغاء</string>
    <string name="dialog_remove">حذف</string>
    <string name="dialog_rename">تعديل الاسم</string>
    <string name="dialog_clear_recents_title">مسح الأخيرة؟</string>
    <string name="dialog_clear_recents_message">سيتم حذف جميع الأرقام من قائمة الأخيرة (لن تتأثر المفضلة).</string>

    <string name="widget_new_transfer">تحويل جديد</string>
    <string name="widget_empty_hint">أضف مفضلات من التطبيق</string>
    <string name="shortcut_new_transfer">تحويل جديد</string>
</resources>
```

Create `app/src/main/res/values/themes.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools">
    <style name="Theme.CashQuick" parent="Theme.AppCompat.DayNight.NoActionBar">
        <item name="colorPrimary">@color/brand_red</item>
        <item name="colorPrimaryDark">@color/canvas_bg</item>
        <item name="colorAccent">@color/brand_red</item>
        <item name="android:windowBackground">@color/canvas_bg</item>
        <item name="android:statusBarColor">@color/canvas_bg</item>
        <item name="android:navigationBarColor">@color/canvas_bg</item>
        <item name="android:windowLightStatusBar" tools:targetApi="m">true</item>
        <item name="alertDialogTheme">@style/ThemeOverlay.CashQuick.Dialog</item>
    </style>

    <style name="ThemeOverlay.CashQuick.Dialog" parent="ThemeOverlay.AppCompat.Dialog.Alert">
        <item name="android:windowBackground">@drawable/bg_dialog</item>
        <item name="colorAccent">@color/brand_red</item>
    </style>
</resources>
```

Create `app/src/main/res/values-night/themes.xml` so status bar icons become crisp white in Dark mode:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools">
    <style name="Theme.CashQuick" parent="Theme.AppCompat.DayNight.NoActionBar">
        <item name="colorPrimary">@color/brand_red</item>
        <item name="colorPrimaryDark">@color/canvas_bg</item>
        <item name="colorAccent">@color/brand_red</item>
        <item name="android:windowBackground">@color/canvas_bg</item>
        <item name="android:statusBarColor">@color/canvas_bg</item>
        <item name="android:navigationBarColor">@color/canvas_bg</item>
        <item name="android:windowLightStatusBar" tools:targetApi="m">false</item>
        <item name="alertDialogTheme">@style/ThemeOverlay.CashQuick.Dialog</item>
    </style>
</resources>
```

- [ ] **Step 2: Create all rounded shape & ripple drawables (`24dp` cards/widgets, `16dp` inputs/buttons/preview, `999dp` pills)**

Create `app/src/main/res/drawable/bg_card.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/surface_card" />
    <corners android:radius="24dp" />
    <stroke android:width="1dp" android:color="@color/stroke_subtle" />
</shape>
```

Create `app/src/main/res/drawable/bg_dialog.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<inset xmlns:android="http://schemas.android.com/apk/res/android"
    android:insetLeft="16dp"
    android:insetTop="16dp"
    android:insetRight="16dp"
    android:insetBottom="16dp">
    <shape android:shape="rectangle">
        <solid android:color="@color/surface_card" />
        <corners android:radius="24dp" />
        <stroke android:width="1dp" android:color="@color/stroke_subtle" />
    </shape>
</inset>
```

Create `app/src/main/res/drawable/bg_input.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/surface_input" />
    <corners android:radius="16dp" />
    <stroke android:width="1dp" android:color="@color/stroke_input" />
</shape>
```

Create `app/src/main/res/drawable/bg_preview.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/surface_preview" />
    <corners android:radius="16dp" />
    <stroke android:width="1dp" android:color="@color/brand_red_soft_stroke" />
</shape>
```

Create `app/src/main/res/drawable/bg_btn_primary.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="@color/ripple_on_primary">
    <item android:id="@android:id/mask">
        <shape android:shape="rectangle">
            <solid android:color="#FFFFFF" />
            <corners android:radius="16dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/brand_red" />
            <corners android:radius="16dp" />
        </shape>
    </item>
</ripple>
```

Create `app/src/main/res/drawable/bg_btn_secondary.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="@color/ripple_neutral">
    <item android:id="@android:id/mask">
        <shape android:shape="rectangle">
            <solid android:color="#FFFFFF" />
            <corners android:radius="16dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/surface_input" />
            <corners android:radius="16dp" />
            <stroke android:width="1dp" android:color="@color/stroke_subtle" />
        </shape>
    </item>
</ripple>
```

Create `app/src/main/res/drawable/bg_pill.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="@color/ripple_neutral">
    <item android:id="@android:id/mask">
        <shape android:shape="rectangle">
            <solid android:color="#FFFFFF" />
            <corners android:radius="999dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/surface_input" />
            <corners android:radius="999dp" />
            <stroke android:width="1dp" android:color="@color/stroke_subtle" />
        </shape>
    </item>
</ripple>
```

Create `app/src/main/res/drawable/bg_pill_selected.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="@color/ripple_on_primary">
    <item android:id="@android:id/mask">
        <shape android:shape="rectangle">
            <solid android:color="#FFFFFF" />
            <corners android:radius="999dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/brand_red_soft" />
            <corners android:radius="999dp" />
            <stroke android:width="1.5dp" android:color="@color/brand_red" />
        </shape>
    </item>
</ripple>
```

Create `app/src/main/res/drawable/bg_badge_vodafone.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/brand_red_soft" />
    <corners android:radius="999dp" />
</shape>
```

Create `app/src/main/res/drawable/bg_badge_other.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/badge_other_bg" />
    <corners android:radius="999dp" />
</shape>
```

Create `app/src/main/res/drawable/bg_icon_circle.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="@color/ripple_neutral">
    <item android:id="@android:id/mask">
        <shape android:shape="oval">
            <solid android:color="#FFFFFF" />
        </shape>
    </item>
    <item>
        <shape android:shape="oval">
            <solid android:color="@android:color/transparent" />
        </shape>
    </item>
</ripple>
```

Create `app/src/main/res/drawable/bg_row_ripple.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<ripple xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="@color/ripple_neutral">
    <item android:id="@android:id/mask">
        <shape android:shape="rectangle">
            <solid android:color="#FFFFFF" />
            <corners android:radius="16dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="@color/surface_input" />
            <corners android:radius="16dp" />
        </shape>
    </item>
</ripple>
```

Create `app/src/main/res/drawable/bg_widget.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/surface_card" />
    <corners android:radius="24dp" />
    <stroke android:width="1dp" android:color="@color/stroke_subtle" />
</shape>
```

Create `app/src/main/res/drawable/bg_widget_btn_primary.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/brand_red" />
    <corners android:radius="999dp" />
</shape>
```

Create `app/src/main/res/drawable/bg_widget_chip.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="@color/surface_input" />
    <corners android:radius="999dp" />
    <stroke android:width="1dp" android:color="@color/stroke_subtle" />
</shape>
```

- [ ] **Step 3: Create crisp minimal vector icons and adaptive/legacy launcher icons**

Create `app/src/main/res/drawable/ic_star_outline.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/text_secondary"
        android:pathData="M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24zM12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_star_filled.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/star_active"
        android:pathData="M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_paste.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="18dp" android:height="18dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/text_primary"
        android:pathData="M19,2h-4.18C14.4,0.84 13.3,0 12,0c-1.3,0 -2.4,0.84 -2.82,2L5,2c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2L21,4c0,-1.1 -0.9,-2 -2,-2zM12,2c0.55,0 1,0.45 1,1s-0.45,1 -1,1 -1,-0.45 -1,-1 0.45,-1 1,-1zM19,20L5,20L5,4h2v3h10L17,4h2v16z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_contacts.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="18dp" android:height="18dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/text_primary"
        android:pathData="M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zM12,14c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_copy.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="18dp" android:height="18dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/text_primary"
        android:pathData="M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2zM19,21H8V7h11v14z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_dial.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="20dp" android:height="20dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/text_on_primary"
        android:pathData="M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_clear.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="20dp" android:height="20dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="@color/text_secondary"
        android:pathData="M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_quick_tile.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:fillColor="#FFFFFF"
        android:pathData="M13,2L4,14h7l-1,8 9,-12h-7l1,-8z"/>
</vector>
```

Create `app/src/main/res/drawable/ic_launcher_foreground.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#FFFFFF"
        android:pathData="M58,28L36,57h17l-3,23 22,-29H55l3,-23z"/>
</vector>
```

Create `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` and `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/launcher_bg" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
```

- [ ] **Step 4: Generate crisp API 23–25 fallback launcher PNGs (`mipmap-mdpi..xxxhdpi`) using Python stdlib (`zlib`/`struct`)**

Run:
```bash
python3 - <<'PY'
import os, struct, zlib

def write_png(path, size, is_round=False):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    # Anti-aliased red rounded squircle/circle with white bolt
    bg = (230, 0, 0, 255)
    fg = (255, 255, 255, 255)
    cx = (size - 1) / 2.0
    cy = (size - 1) / 2.0
    r = size * 0.46
    corner = size * 0.24

    def in_bolt(nx, ny):
        # Normalized polygon in [0..1]x[0..1] matching ic_launcher_foreground (58,28 -> 36,57 -> 53,57 -> 50,80 -> 72,51 -> 55,51)
        poly = [(58/108, 28/108), (36/108, 57/108), (53/108, 57/108), (50/108, 80/108), (72/108, 51/108), (55/108, 51/108)]
        inside = False
        j = len(poly) - 1
        for i in range(len(poly)):
            xi, yi = poly[i]
            xj, yj = poly[j]
            if ((yi > ny) != (yj > ny)) and (nx < (xj - xi) * (ny - yi) / (yj - yi + 1e-12) + xi):
                inside = not inside
            j = i
        return inside

    def in_shape(x, y):
        dx = abs(x - cx)
        dy = abs(y - cy)
        if is_round:
            return (dx * dx + dy * dy) <= r * r
        inner = r - corner
        qx = max(dx - inner, 0.0)
        qy = max(dy - inner, 0.0)
        return (qx * qx + qy * qy) <= corner * corner

    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            # 2x2 supersampling for crisp edges
            a_sum = 0.0
            fg_sum = 0.0
            for sy in (0.25, 0.75):
                for sx in (0.25, 0.75):
                    px, py = x + sx - 0.5, y + sy - 0.5
                    if in_shape(px, py):
                        a_sum += 0.25
                        if in_bolt(px / size, py / size):
                            fg_sum += 0.25
            if a_sum == 0:
                row.extend((0, 0, 0, 0))
            else:
                t = fg_sum / a_sum
                cr = int(round(bg[0] * (1 - t) + fg[0] * t))
                cg = int(round(bg[1] * (1 - t) + fg[1] * t))
                cb = int(round(bg[2] * (1 - t) + fg[2] * t))
                ca = int(round(255 * a_sum))
                row.extend((cr, cg, cb, ca))
        rows.append(bytes(row))

    raw = b"".join(rows)
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)

densities = [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]
base = "app/src/main/res"
for name, sz in densities:
    write_png(f"{base}/mipmap-{name}/ic_launcher.png", sz, is_round=False)
    write_png(f"{base}/mipmap-{name}/ic_launcher_round.png", sz, is_round=True)
print("Generated launcher icons successfully.")
PY
```
Expected: `Generated launcher icons successfully.`

- [ ] **Step 5: Verify Android resources compile cleanly**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:processDebugResources
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/res/
git commit -m "feat: add minimal rounded design system, light/dark themes, and launcher icons"
```

---

### Task 6: Main Screen Layouts, `DigitInputFilters`, and `MainActivity`

**Files:**
- Create: `app/src/main/res/layout/activity_main.xml`
- Create: `app/src/main/res/layout/item_favorite.xml`
- Create: `app/src/main/res/layout/item_recent.xml`
- Create: `app/src/main/res/layout/dialog_favorite_label.xml`
- Create: `app/src/main/java/com/cashquick/ussd/ui/DigitInputFilters.kt`
- Create: `app/src/main/java/com/cashquick/ussd/ui/MainActivity.kt`

**Interfaces:**
- Consumes: `DigitNormalizer`, `EgyptianPhoneParser`, `EgyptianCarrier`, `PhoneParseResult`, `UssdCodeBuilder`, `AmountResult`, `SavedContact`, `ContactsState`, `ContactsStateReducer`, `FavoriteActionResult`, `ContactsStore`
- Produces:
  - `MainActivity.EXTRA_PREFILL_NUMBER = "extra_prefill_number"`
  - `MainActivity.EXTRA_PREFILL_LABEL = "extra_prefill_label"`
  - `MainActivity.EXTRA_FOCUS_PHONE = "extra_focus_phone"`
  - `MainActivity.onFavoritesChangedCallback` (wired in Task 7 to refresh Widget & App Shortcuts)

- [ ] **Step 1: Create `activity_main.xml`, `item_favorite.xml`, `item_recent.xml`, and `dialog_favorite_label.xml`**

Create `app/src/main/res/layout/activity_main.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<ScrollView xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@+id/rootScroll"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:background="@color/canvas_bg"
    android:clipToPadding="false"
    android:fillViewport="true"
    android:fitsSystemWindows="true">

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="vertical"
        android:paddingStart="16dp"
        android:paddingTop="14dp"
        android:paddingEnd="16dp"
        android:paddingBottom="28dp">

        <!-- Top Header -->
        <LinearLayout
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:gravity="center_vertical"
            android:orientation="horizontal"
            android:paddingBottom="14dp">

            <TextView
                android:layout_width="0dp"
                android:layout_height="wrap_content"
                android:layout_weight="1"
                android:text="@string/app_name"
                android:textColor="@color/text_primary"
                android:textSize="22sp"
                android:textStyle="bold" />

            <TextView
                android:id="@+id/btnBalance"
                android:layout_width="wrap_content"
                android:layout_height="36dp"
                android:background="@drawable/bg_pill"
                android:clickable="true"
                android:focusable="true"
                android:gravity="center"
                android:paddingStart="14dp"
                android:paddingEnd="14dp"
                android:text="@string/btn_balance"
                android:textColor="@color/text_primary"
                android:textSize="13sp"
                android:textStyle="bold" />
        </LinearLayout>

        <!-- Primary Transfer Card -->
        <LinearLayout
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:background="@drawable/bg_card"
            android:orientation="vertical"
            android:padding="18dp">

            <!-- Phone Label + Attached Contact Name -->
            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingBottom="8dp">

                <TextView
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:text="@string/label_phone"
                    android:textColor="@color/text_secondary"
                    android:textSize="13sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/tvContactLabel"
                    android:layout_width="0dp"
                    android:layout_height="wrap_content"
                    android:layout_marginStart="8dp"
                    android:layout_weight="1"
                    android:ellipsize="end"
                    android:maxLines="1"
                    android:textColor="@color/brand_red"
                    android:textSize="13sp"
                    android:textStyle="bold"
                    android:visibility="gone" />
            </LinearLayout>

            <!-- Phone Input Box -->
            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="54dp"
                android:background="@drawable/bg_input"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingStart="14dp"
                android:paddingEnd="6dp">

                <EditText
                    android:id="@+id/etPhone"
                    android:layout_width="0dp"
                    android:layout_height="match_parent"
                    android:layout_weight="1"
                    android:background="@null"
                    android:fontFeatureSettings="tnum"
                    android:gravity="center_vertical|start"
                    android:hint="@string/hint_phone"
                    android:imeOptions="actionNext"
                    android:importantForAutofill="no"
                    android:inputType="phone"
                    android:maxLines="1"
                    android:textColor="@color/text_primary"
                    android:textColorHint="@color/text_hint"
                    android:textDirection="ltr"
                    android:textSize="18sp"
                    android:textStyle="bold" />

                <ImageButton
                    android:id="@+id/btnClearPhone"
                    android:layout_width="36dp"
                    android:layout_height="36dp"
                    android:background="@drawable/bg_icon_circle"
                    android:contentDescription="@string/cd_clear"
                    android:padding="8dp"
                    android:src="@drawable/ic_clear"
                    android:visibility="gone" />

                <ImageButton
                    android:id="@+id/btnStar"
                    android:layout_width="40dp"
                    android:layout_height="40dp"
                    android:background="@drawable/bg_icon_circle"
                    android:contentDescription="@string/cd_favorite"
                    android:padding="8dp"
                    android:src="@drawable/ic_star_outline" />
            </LinearLayout>

            <!-- Smart Recognition & Visual Grouping Row -->
            <LinearLayout
                android:id="@+id/rowPhoneFeedback"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="8dp"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:visibility="gone">

                <TextView
                    android:id="@+id/tvCarrierBadge"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:background="@drawable/bg_badge_vodafone"
                    android:paddingStart="10dp"
                    android:paddingTop="3dp"
                    android:paddingEnd="10dp"
                    android:paddingBottom="3dp"
                    android:textColor="@color/brand_red"
                    android:textSize="12sp"
                    android:textStyle="bold"
                    android:visibility="gone" />

                <TextView
                    android:id="@+id/tvFormattedPhone"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:layout_marginStart="8dp"
                    android:fontFeatureSettings="tnum"
                    android:textColor="@color/text_primary"
                    android:textDirection="ltr"
                    android:textSize="13sp"
                    android:textStyle="bold"
                    android:visibility="gone" />

                <TextView
                    android:id="@+id/tvPhoneStatus"
                    android:layout_width="0dp"
                    android:layout_height="wrap_content"
                    android:layout_marginStart="8dp"
                    android:layout_weight="1"
                    android:textColor="@color/text_secondary"
                    android:textSize="12sp" />
            </LinearLayout>

            <!-- Inline Paste & Contacts Pills -->
            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="10dp"
                android:orientation="horizontal">

                <TextView
                    android:id="@+id/btnPaste"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:background="@drawable/bg_pill"
                    android:clickable="true"
                    android:drawablePadding="6dp"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingStart="14dp"
                    android:paddingEnd="14dp"
                    android:text="@string/btn_paste"
                    android:textColor="@color/text_primary"
                    android:textSize="13sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/btnContacts"
                    android:layout_width="wrap_content"
                    android:layout_height="36dp"
                    android:layout_marginStart="8dp"
                    android:background="@drawable/bg_pill"
                    android:clickable="true"
                    android:drawablePadding="6dp"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingStart="14dp"
                    android:paddingEnd="14dp"
                    android:text="@string/btn_contacts"
                    android:textColor="@color/text_primary"
                    android:textSize="13sp"
                    android:textStyle="bold" />
            </LinearLayout>

            <!-- Amount Section -->
            <TextView
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:layout_marginTop="16dp"
                android:paddingBottom="8dp"
                android:text="@string/label_amount"
                android:textColor="@color/text_secondary"
                android:textSize="13sp"
                android:textStyle="bold" />

            <EditText
                android:id="@+id/etAmount"
                android:layout_width="match_parent"
                android:layout_height="54dp"
                android:background="@drawable/bg_input"
                android:fontFeatureSettings="tnum"
                android:gravity="center_vertical|start"
                android:hint="@string/hint_amount"
                android:imeOptions="actionDone"
                android:importantForAutofill="no"
                android:inputType="number"
                android:maxLines="1"
                android:paddingStart="14dp"
                android:paddingEnd="14dp"
                android:textColor="@color/text_primary"
                android:textColorHint="@color/text_hint"
                android:textDirection="ltr"
                android:textSize="18sp"
                android:textStyle="bold" />

            <TextView
                android:id="@+id/tvAmountError"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="6dp"
                android:textColor="@color/error_text"
                android:textSize="12sp"
                android:visibility="gone" />

            <!-- Quick Amount Pills (100 / 200 / 500 / 1000) -->
            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="10dp"
                android:orientation="horizontal">

                <TextView
                    android:id="@+id/chip100"
                    android:layout_width="0dp"
                    android:layout_height="36dp"
                    android:layout_marginEnd="6dp"
                    android:layout_weight="1"
                    android:background="@drawable/bg_pill"
                    android:clickable="true"
                    android:focusable="true"
                    android:fontFeatureSettings="tnum"
                    android:gravity="center"
                    android:text="@string/amount_100"
                    android:textColor="@color/text_primary"
                    android:textSize="14sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/chip200"
                    android:layout_width="0dp"
                    android:layout_height="36dp"
                    android:layout_marginEnd="6dp"
                    android:layout_weight="1"
                    android:background="@drawable/bg_pill"
                    android:clickable="true"
                    android:focusable="true"
                    android:fontFeatureSettings="tnum"
                    android:gravity="center"
                    android:text="@string/amount_200"
                    android:textColor="@color/text_primary"
                    android:textSize="14sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/chip500"
                    android:layout_width="0dp"
                    android:layout_height="36dp"
                    android:layout_marginEnd="6dp"
                    android:layout_weight="1"
                    android:background="@drawable/bg_pill"
                    android:clickable="true"
                    android:focusable="true"
                    android:fontFeatureSettings="tnum"
                    android:gravity="center"
                    android:text="@string/amount_500"
                    android:textColor="@color/text_primary"
                    android:textSize="14sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/chip1000"
                    android:layout_width="0dp"
                    android:layout_height="36dp"
                    android:layout_weight="1"
                    android:background="@drawable/bg_pill"
                    android:clickable="true"
                    android:focusable="true"
                    android:fontFeatureSettings="tnum"
                    android:gravity="center"
                    android:text="@string/amount_1000"
                    android:textColor="@color/text_primary"
                    android:textSize="14sp"
                    android:textStyle="bold" />
            </LinearLayout>

            <!-- Live USSD Code Preview -->
            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="16dp"
                android:background="@drawable/bg_preview"
                android:gravity="center"
                android:orientation="vertical"
                android:padding="12dp">

                <TextView
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:text="@string/label_code_preview"
                    android:textColor="@color/text_secondary"
                    android:textSize="11sp" />

                <TextView
                    android:id="@+id/tvCodePreview"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:layout_marginTop="2dp"
                    android:fontFeatureSettings="tnum"
                    android:letterSpacing="0.03"
                    android:text="*9*7*-----------*---#"
                    android:textColor="@color/brand_red"
                    android:textDirection="ltr"
                    android:textSize="17sp"
                    android:textStyle="bold" />
            </LinearLayout>

            <!-- Primary Transfer & Copy Buttons -->
            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="14dp"
                android:orientation="horizontal">

                <TextView
                    android:id="@+id/btnTransfer"
                    android:layout_width="0dp"
                    android:layout_height="52dp"
                    android:layout_marginEnd="8dp"
                    android:layout_weight="2"
                    android:background="@drawable/bg_btn_primary"
                    android:clickable="true"
                    android:drawablePadding="8dp"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingStart="16dp"
                    android:paddingEnd="16dp"
                    android:text="@string/btn_transfer"
                    android:textColor="@color/text_on_primary"
                    android:textSize="16sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/btnCopy"
                    android:layout_width="0dp"
                    android:layout_height="52dp"
                    android:layout_weight="1"
                    android:background="@drawable/bg_btn_secondary"
                    android:clickable="true"
                    android:drawablePadding="6dp"
                    android:focusable="true"
                    android:gravity="center"
                    android:paddingStart="10dp"
                    android:paddingEnd="10dp"
                    android:text="@string/btn_copy"
                    android:textColor="@color/text_primary"
                    android:textSize="13sp"
                    android:textStyle="bold" />
            </LinearLayout>
        </LinearLayout>

        <!-- Favorites Section Card -->
        <LinearLayout
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="14dp"
            android:background="@drawable/bg_card"
            android:orientation="vertical"
            android:padding="16dp">

            <TextView
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:paddingBottom="10dp"
                android:text="@string/section_favorites"
                android:textColor="@color/text_primary"
                android:textSize="15sp"
                android:textStyle="bold" />

            <TextView
                android:id="@+id/tvEmptyFavorites"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:text="@string/empty_favorites"
                android:textColor="@color/text_secondary"
                android:textSize="13sp" />

            <LinearLayout
                android:id="@+id/containerFavorites"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:orientation="vertical" />
        </LinearLayout>

        <!-- Recents Section Card -->
        <LinearLayout
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginTop="14dp"
            android:background="@drawable/bg_card"
            android:orientation="vertical"
            android:padding="16dp">

            <LinearLayout
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:gravity="center_vertical"
                android:orientation="horizontal"
                android:paddingBottom="10dp">

                <TextView
                    android:layout_width="0dp"
                    android:layout_height="wrap_content"
                    android:layout_weight="1"
                    android:text="@string/section_recents"
                    android:textColor="@color/text_primary"
                    android:textSize="15sp"
                    android:textStyle="bold" />

                <TextView
                    android:id="@+id/btnClearRecents"
                    android:layout_width="wrap_content"
                    android:layout_height="wrap_content"
                    android:background="@drawable/bg_pill"
                    android:clickable="true"
                    android:focusable="true"
                    android:paddingStart="12dp"
                    android:paddingTop="4dp"
                    android:paddingEnd="12dp"
                    android:paddingBottom="4dp"
                    android:text="@string/btn_clear_all"
                    android:textColor="@color/text_secondary"
                    android:textSize="12sp"
                    android:visibility="gone" />
            </LinearLayout>

            <TextView
                android:id="@+id/tvEmptyRecents"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:text="@string/empty_recents"
                android:textColor="@color/text_secondary"
                android:textSize="13sp" />

            <LinearLayout
                android:id="@+id/containerRecents"
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:orientation="vertical" />
        </LinearLayout>
    </LinearLayout>
</ScrollView>
```

Create `app/src/main/res/layout/item_favorite.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginBottom="8dp"
    android:background="@drawable/bg_row_ripple"
    android:clickable="true"
    android:focusable="true"
    android:gravity="center_vertical"
    android:orientation="horizontal"
    android:paddingStart="14dp"
    android:paddingTop="10dp"
    android:paddingEnd="10dp"
    android:paddingBottom="10dp">

    <LinearLayout
        android:layout_width="0dp"
        android:layout_height="wrap_content"
        android:layout_weight="1"
        android:orientation="vertical">

        <TextView
            android:id="@+id/tvFavTitle"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:ellipsize="end"
            android:maxLines="1"
            android:textColor="@color/text_primary"
            android:textSize="14sp"
            android:textStyle="bold" />

        <TextView
            android:id="@+id/tvFavNumber"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:layout_marginTop="2dp"
            android:fontFeatureSettings="tnum"
            android:textColor="@color/text_secondary"
            android:textDirection="ltr"
            android:textSize="13sp" />
    </LinearLayout>

    <TextView
        android:id="@+id/tvFavCarrier"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_marginStart="8dp"
        android:background="@drawable/bg_badge_vodafone"
        android:paddingStart="10dp"
        android:paddingTop="3dp"
        android:paddingEnd="10dp"
        android:paddingBottom="3dp"
        android:textColor="@color/brand_red"
        android:textSize="11sp"
        android:textStyle="bold" />
</LinearLayout>
```

Create `app/src/main/res/layout/item_recent.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginBottom="8dp"
    android:background="@drawable/bg_row_ripple"
    android:clickable="true"
    android:focusable="true"
    android:gravity="center_vertical"
    android:orientation="horizontal"
    android:paddingStart="14dp"
    android:paddingTop="10dp"
    android:paddingEnd="8dp"
    android:paddingBottom="10dp">

    <LinearLayout
        android:layout_width="0dp"
        android:layout_height="wrap_content"
        android:layout_weight="1"
        android:orientation="vertical">

        <TextView
            android:id="@+id/tvRecTitle"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:ellipsize="end"
            android:maxLines="1"
            android:textColor="@color/text_primary"
            android:textSize="14sp"
            android:textStyle="bold" />

        <TextView
            android:id="@+id/tvRecSub"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:layout_marginTop="2dp"
            android:fontFeatureSettings="tnum"
            android:textColor="@color/text_secondary"
            android:textDirection="ltr"
            android:textSize="12sp" />
    </LinearLayout>

    <TextView
        android:id="@+id/btnLastAmountPill"
        android:layout_width="wrap_content"
        android:layout_height="32dp"
        android:layout_marginStart="6dp"
        android:background="@drawable/bg_pill"
        android:clickable="true"
        android:focusable="true"
        android:fontFeatureSettings="tnum"
        android:gravity="center"
        android:paddingStart="10dp"
        android:paddingEnd="10dp"
        android:textColor="@color/brand_red"
        android:textSize="12sp"
        android:textStyle="bold"
        android:visibility="gone" />

    <ImageButton
        android:id="@+id/btnRecStar"
        android:layout_width="36dp"
        android:layout_height="36dp"
        android:layout_marginStart="4dp"
        android:background="@drawable/bg_icon_circle"
        android:contentDescription="@string/cd_favorite"
        android:padding="7dp"
        android:src="@drawable/ic_star_outline" />
</LinearLayout>
```

Create `app/src/main/res/layout/dialog_favorite_label.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:orientation="vertical"
    android:paddingStart="20dp"
    android:paddingTop="12dp"
    android:paddingEnd="20dp"
    android:paddingBottom="8dp">

    <EditText
        android:id="@+id/etFavoriteLabel"
        android:layout_width="match_parent"
        android:layout_height="48dp"
        android:background="@drawable/bg_input"
        android:hint="@string/dialog_favorite_hint"
        android:importantForAutofill="no"
        android:inputType="textPersonName"
        android:maxLength="24"
        android:maxLines="1"
        android:paddingStart="14dp"
        android:paddingEnd="14dp"
        android:textColor="@color/text_primary"
        android:textColorHint="@color/text_hint"
        android:textSize="15sp" />
</LinearLayout>
```

- [ ] **Step 2: Create `DigitInputFilters.kt` for live Arabic/Persian → English numeral conversion**

Create `app/src/main/java/com/cashquick/ussd/ui/DigitInputFilters.kt`:
```kotlin
package com.cashquick.ussd.ui

import android.text.InputFilter
import android.text.Spanned
import com.cashquick.ussd.domain.DigitNormalizer

object DigitInputFilters {

    /**
     * Converts Arabic-Indic and Persian digits to ASCII 0-9 live while still allowing
     * pasted phone formatting characters (+, spaces, dashes, parens) so TextWatcher
     * can normalize pasted strings like "+20 10 60575945" or full WhatsApp messages.
     */
    fun phoneNormalizingFilter(): InputFilter = InputFilter { source, start, end, _, _, _ ->
        val raw = source.subSequence(start, end).toString()
        val converted = DigitNormalizer.toAsciiDigits(raw)
        if (converted == raw) null else converted
    }

    /**
     * Converts Arabic-Indic and Persian digits to ASCII 0-9 and keeps digits only.
     */
    fun amountDigitsOnlyFilter(): InputFilter = InputFilter { source, start, end, _, _, _ ->
        val raw = source.subSequence(start, end).toString()
        val digits = DigitNormalizer.digitsOnly(raw)
        if (digits == raw) null else digits
    }
}
```

- [ ] **Step 3: Implement `MainActivity.kt`**

Create `app/src/main/java/com/cashquick/ussd/ui/MainActivity.kt`:
```kotlin
package com.cashquick.ussd.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.data.ContactsStore
import com.cashquick.ussd.domain.AmountResult
import com.cashquick.ussd.domain.ContactsState
import com.cashquick.ussd.domain.ContactsStateReducer
import com.cashquick.ussd.domain.EgyptianCarrier
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.FavoriteActionResult
import com.cashquick.ussd.domain.PhoneParseResult
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.domain.UssdCodeBuilder

class MainActivity : AppCompatActivity() {

    private lateinit var store: ContactsStore
    private var contactsState = ContactsState()
    private var attachedContactNumber = ""
    private var attachedContactLabel = ""

    private var updatingPhoneText = false
    private var updatingAmountText = false

    private lateinit var etPhone: EditText
    private lateinit var etAmount: EditText
    private lateinit var btnClearPhone: ImageButton
    private lateinit var btnStar: ImageButton
    private lateinit var rowPhoneFeedback: View
    private lateinit var tvCarrierBadge: TextView
    private lateinit var tvFormattedPhone: TextView
    private lateinit var tvPhoneStatus: TextView
    private lateinit var tvContactLabel: TextView
    private lateinit var tvAmountError: TextView
    private lateinit var tvCodePreview: TextView

    private lateinit var quickAmountChips: List<Pair<String, TextView>>
    private lateinit var containerFavorites: LinearLayout
    private lateinit var tvEmptyFavorites: TextView
    private lateinit var containerRecents: LinearLayout
    private lateinit var tvEmptyRecents: TextView
    private lateinit var btnClearRecents: TextView

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        readPickedContact(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = ContactsStore(this)
        bindViews()
        setupInputHandlers()
        setupButtons()
        reloadContactsAndRender()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun bindViews() {
        etPhone = findViewById(R.id.etPhone)
        etAmount = findViewById(R.id.etAmount)
        btnClearPhone = findViewById(R.id.btnClearPhone)
        btnStar = findViewById(R.id.btnStar)
        rowPhoneFeedback = findViewById(R.id.rowPhoneFeedback)
        tvCarrierBadge = findViewById(R.id.tvCarrierBadge)
        tvFormattedPhone = findViewById(R.id.tvFormattedPhone)
        tvPhoneStatus = findViewById(R.id.tvPhoneStatus)
        tvContactLabel = findViewById(R.id.tvContactLabel)
        tvAmountError = findViewById(R.id.tvAmountError)
        tvCodePreview = findViewById(R.id.tvCodePreview)

        quickAmountChips = listOf(
            "100" to findViewById(R.id.chip100),
            "200" to findViewById(R.id.chip200),
            "500" to findViewById(R.id.chip500),
            "1000" to findViewById(R.id.chip1000)
        )

        containerFavorites = findViewById(R.id.containerFavorites)
        tvEmptyFavorites = findViewById(R.id.tvEmptyFavorites)
        containerRecents = findViewById(R.id.containerRecents)
        tvEmptyRecents = findViewById(R.id.tvEmptyRecents)
        btnClearRecents = findViewById(R.id.btnClearRecents)

        findViewById<TextView>(R.id.btnPaste).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_paste, 0, 0, 0)
        findViewById<TextView>(R.id.btnContacts).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_contacts, 0, 0, 0)
        findViewById<TextView>(R.id.btnTransfer).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_dial, 0, 0, 0)
        findViewById<TextView>(R.id.btnCopy).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_copy, 0, 0, 0)
    }

    private fun setupInputHandlers() {
        etPhone.filters = arrayOf(DigitInputFilters.phoneNormalizingFilter())
        etPhone.addTextChangedListener(object : TextWatcher {
            private var insertedCount = 0

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                insertedCount = after
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                if (updatingPhoneText) return
                val raw = s?.toString().orEmpty()
                val shouldAutoNormalize = insertedCount > 1 ||
                    (raw.length >= 12 && EgyptianPhoneParser.parse(raw) is PhoneParseResult.Valid)

                if (shouldAutoNormalize) {
                    val extracted = EgyptianPhoneParser.extractFromText(raw)
                        ?: EgyptianPhoneParser.normalizeDirect(raw)
                    if (extracted != raw) {
                        setPhoneTextProgrammatically(extracted)
                        return
                    }
                }

                syncAttachedLabelWithPhone(raw)
                updatePhoneUi()
                updatePreview()
            }
        })

        etAmount.filters = arrayOf(
            DigitInputFilters.amountDigitsOnlyFilter(),
            InputFilter.LengthFilter(UssdCodeBuilder.MAX_AMOUNT_DIGITS)
        )
        etAmount.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updatingAmountText) return
                val raw = s?.toString().orEmpty()
                if (raw.length > 1 && raw.startsWith("0")) {
                    val normalized = UssdCodeBuilder.normalizeAmount(raw)
                    val target = if (normalized == "0") "" else normalized
                    setAmountTextProgrammatically(target)
                    return
                }
                tvAmountError.visibility = View.GONE
                updateQuickAmountChips()
                updatePreview()
            }
        })
        etAmount.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                performTransfer()
                true
            } else {
                false
            }
        }
    }

    private fun setupButtons() {
        findViewById<View>(R.id.btnBalance).setOnClickListener {
            dialOrCopyFallback(UssdCodeBuilder.buildBalanceCode())
        }

        btnClearPhone.setOnClickListener {
            attachLabel("", "")
            setPhoneTextProgrammatically("")
            etPhone.requestFocus()
        }

        btnStar.setOnClickListener { onStarTapped() }
        findViewById<View>(R.id.btnPaste).setOnClickListener { pasteFromClipboard() }
        findViewById<View>(R.id.btnContacts).setOnClickListener { launchContactPicker() }
        findViewById<View>(R.id.btnTransfer).setOnClickListener { performTransfer() }
        findViewById<View>(R.id.btnCopy).setOnClickListener { copyCurrentCode() }
        btnClearRecents.setOnClickListener { confirmClearRecents() }

        for ((value, chip) in quickAmountChips) {
            chip.setOnClickListener {
                setAmountTextProgrammatically(value)
                tvAmountError.visibility = View.GONE
                updateQuickAmountChips()
                updatePreview()
            }
        }
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        when (incoming.action) {
            Intent.ACTION_SEND -> {
                if (incoming.type == "text/plain") {
                    val sharedText = incoming.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                    val extracted = EgyptianPhoneParser.extractFromText(sharedText)
                    if (extracted != null) {
                        attachLabel(extracted, ContactsStateReducer.findLabel(contactsState, extracted))
                        setPhoneTextProgrammatically(extracted)
                        focusAmountWithKeyboard()
                    } else {
                        showToast(getString(R.string.toast_no_number_in_share))
                    }
                }
            }
            else -> {
                val prefillNumber = incoming.getStringExtra(EXTRA_PREFILL_NUMBER)
                if (!prefillNumber.isNullOrBlank()) {
                    val normalized = EgyptianPhoneParser.normalizeDirect(prefillNumber)
                    val prefillLabel = incoming.getStringExtra(EXTRA_PREFILL_LABEL).orEmpty()
                    attachLabel(
                        normalized,
                        prefillLabel.ifBlank { ContactsStateReducer.findLabel(contactsState, normalized) }
                    )
                    setPhoneTextProgrammatically(normalized)
                    focusAmountWithKeyboard()
                } else if (incoming.getBooleanExtra(EXTRA_FOCUS_PHONE, false)) {
                    etPhone.requestFocus()
                    showKeyboard(etPhone)
                }
            }
        }
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        if (clip == null || clip.itemCount == 0) {
            showToast(getString(R.string.toast_clipboard_empty))
            return
        }
        val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            showToast(getString(R.string.toast_clipboard_empty))
            return
        }
        val extracted = EgyptianPhoneParser.extractFromText(text)
        if (extracted != null) {
            attachLabel(extracted, ContactsStateReducer.findLabel(contactsState, extracted))
            setPhoneTextProgrammatically(extracted)
            focusAmountWithKeyboard()
        } else {
            showToast(getString(R.string.toast_no_number_in_clipboard))
        }
    }

    private fun launchContactPicker() {
        val pickIntent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
        try {
            contactPickerLauncher.launch(pickIntent)
        } catch (_: ActivityNotFoundException) {
            showToast(getString(R.string.toast_no_contacts_app))
        }
    }

    private fun readPickedContact(uri: Uri) {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
        )
        try {
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val rawNumber = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else ""
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val normalized = EgyptianPhoneParser.extractFromText(rawNumber)
                        ?: EgyptianPhoneParser.normalizeDirect(rawNumber)
                    attachLabel(normalized, displayName.trim())
                    setPhoneTextProgrammatically(normalized)
                    if (EgyptianPhoneParser.parse(normalized) is PhoneParseResult.Valid) {
                        focusAmountWithKeyboard()
                    }
                }
            }
        } catch (_: SecurityException) {
            showToast(getString(R.string.toast_no_contacts_app))
        }
    }

    private fun onStarTapped() {
        val parseResult = EgyptianPhoneParser.parse(etPhone.text.toString())
        if (parseResult !is PhoneParseResult.Valid) {
            showPhoneValidationError(parseResult)
            return
        }
        val number = parseResult.normalized
        if (ContactsStateReducer.isFavorite(contactsState, number)) {
            contactsState = store.removeFavorite(number)
            onContactsStateMutated(favoritesChanged = true)
            showToast(getString(R.string.toast_favorite_removed))
        } else {
            val suggested = attachedContactLabel.ifBlank {
                ContactsStateReducer.findLabel(contactsState, number)
            }
            showFavoriteLabelDialog(
                title = getString(R.string.dialog_favorite_title),
                initialLabel = suggested,
                number = number
            )
        }
    }

    private fun showFavoriteLabelDialog(title: String, initialLabel: String, number: String) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_favorite_label, null)
        val input = view.findViewById<EditText>(R.id.etFavoriteLabel)
        input.setText(initialLabel)
        input.setSelection(input.text.length)

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(view)
            .setPositiveButton(R.string.dialog_save) { _, _ ->
                val label = input.text.toString().trim()
                when (val result = store.saveFavorite(number, label)) {
                    is FavoriteActionResult.Updated -> {
                        contactsState = result.state
                        if (EgyptianPhoneParser.normalizeDirect(etPhone.text.toString()) == number) {
                            attachLabel(number, label)
                        }
                        onContactsStateMutated(favoritesChanged = true)
                        showToast(getString(R.string.toast_favorite_saved))
                    }
                    FavoriteActionResult.LimitReached -> {
                        showToast(getString(R.string.toast_favorite_limit))
                    }
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun performTransfer() {
        val codePair = validateAndBuildCode() ?: return
        val (validPhone, validAmount) = codePair
        val code = UssdCodeBuilder.buildTransferCode(validPhone.normalized, validAmount.normalized)

        contactsState = store.recordTransfer(
            number = validPhone.normalized,
            label = attachedContactLabel,
            amount = validAmount.normalized
        )
        onContactsStateMutated(favoritesChanged = false)
        dialOrCopyFallback(code)
    }

    private fun copyCurrentCode() {
        val codePair = validateAndBuildCode() ?: return
        val (validPhone, validAmount) = codePair
        val code = UssdCodeBuilder.buildTransferCode(validPhone.normalized, validAmount.normalized)
        copyToClipboard(code)
        showToast(getString(R.string.toast_copied, code))
    }

    private fun validateAndBuildCode(): Pair<PhoneParseResult.Valid, AmountResult.Valid>? {
        val phoneResult = EgyptianPhoneParser.parse(etPhone.text.toString())
        if (phoneResult !is PhoneParseResult.Valid) {
            showPhoneValidationError(phoneResult)
            etPhone.requestFocus()
            return null
        }

        val amountResult = UssdCodeBuilder.validateAmount(etAmount.text.toString())
        if (amountResult !is AmountResult.Valid) {
            tvAmountError.text = when (amountResult) {
                AmountResult.Empty -> getString(R.string.err_amount_empty)
                AmountResult.InvalidZero -> getString(R.string.err_amount_zero)
                is AmountResult.Valid -> ""
            }
            tvAmountError.visibility = View.VISIBLE
            etAmount.requestFocus()
            return null
        }

        tvAmountError.visibility = View.GONE
        return phoneResult to amountResult
    }

    private fun dialOrCopyFallback(ussdCode: String) {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse(UssdCodeBuilder.toDialUriString(ussdCode)))
        try {
            startActivity(dialIntent)
        } catch (_: ActivityNotFoundException) {
            copyToClipboard(ussdCode)
            showToast(getString(R.string.toast_no_dialer_copied))
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("USSD", text))
    }

    private fun confirmClearRecents() {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_clear_recents_title)
            .setMessage(R.string.dialog_clear_recents_message)
            .setPositiveButton(R.string.btn_clear_all) { _, _ ->
                contactsState = store.clearRecents()
                onContactsStateMutated(favoritesChanged = false)
                showToast(getString(R.string.toast_recents_cleared))
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun setPhoneTextProgrammatically(value: String) {
        updatingPhoneText = true
        etPhone.setText(value)
        etPhone.setSelection(value.length)
        updatingPhoneText = false
        syncAttachedLabelWithPhone(value)
        updatePhoneUi()
        updatePreview()
    }

    private fun setAmountTextProgrammatically(value: String) {
        updatingAmountText = true
        etAmount.setText(value)
        etAmount.setSelection(value.length)
        updatingAmountText = false
    }

    private fun attachLabel(number: String, label: String) {
        attachedContactNumber = number
        attachedContactLabel = label.trim()
    }

    private fun syncAttachedLabelWithPhone(rawPhone: String) {
        val normalized = EgyptianPhoneParser.normalizeDirect(rawPhone)
        if (normalized != attachedContactNumber) {
            attachedContactNumber = normalized
            attachedContactLabel = if (normalized.length == 11) {
                ContactsStateReducer.findLabel(contactsState, normalized)
            } else {
                ""
            }
        }
        tvContactLabel.text = attachedContactLabel
        tvContactLabel.visibility = if (attachedContactLabel.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun updatePhoneUi() {
        val raw = etPhone.text.toString()
        btnClearPhone.visibility = if (raw.isNotEmpty()) View.VISIBLE else View.GONE

        when (val result = EgyptianPhoneParser.parse(raw)) {
            PhoneParseResult.Empty -> {
                rowPhoneFeedback.visibility = View.GONE
                updateStarIcon(isFav = false, enabled = false)
            }
            is PhoneParseResult.Valid -> {
                rowPhoneFeedback.visibility = View.VISIBLE
                applyCarrierBadge(tvCarrierBadge, result.carrier)
                tvCarrierBadge.visibility = View.VISIBLE
                tvFormattedPhone.text = result.formatted
                tvFormattedPhone.visibility = View.VISIBLE
                if (result.carrier == EgyptianCarrier.VODAFONE) {
                    tvPhoneStatus.text = ""
                } else {
                    tvPhoneStatus.text = getString(R.string.note_other_wallet)
                    tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                }
                updateStarIcon(
                    isFav = ContactsStateReducer.isFavorite(contactsState, result.normalized),
                    enabled = true
                )
            }
            is PhoneParseResult.Incomplete -> {
                rowPhoneFeedback.visibility = View.VISIBLE
                if (result.carrierHint != null) {
                    applyCarrierBadge(tvCarrierBadge, result.carrierHint)
                    tvCarrierBadge.visibility = View.VISIBLE
                } else {
                    tvCarrierBadge.visibility = View.GONE
                }
                tvFormattedPhone.visibility = View.GONE
                tvPhoneStatus.text = getString(R.string.phone_counter_format, result.digits.length)
                tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                updateStarIcon(isFav = false, enabled = false)
            }
            is PhoneParseResult.InvalidPrefix, is PhoneParseResult.InvalidLength -> {
                showPhoneValidationError(result)
                updateStarIcon(isFav = false, enabled = false)
            }
        }
    }

    private fun showPhoneValidationError(result: PhoneParseResult) {
        rowPhoneFeedback.visibility = View.VISIBLE
        tvCarrierBadge.visibility = View.GONE
        tvFormattedPhone.visibility = View.GONE
        tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.error_text))
        tvPhoneStatus.text = when (result) {
            PhoneParseResult.Empty -> getString(R.string.err_phone_empty)
            is PhoneParseResult.InvalidPrefix -> getString(R.string.err_phone_prefix)
            is PhoneParseResult.InvalidLength, is PhoneParseResult.Incomplete ->
                getString(R.string.err_phone_length)
            is PhoneParseResult.Valid -> ""
        }
    }

    private fun updateStarIcon(isFav: Boolean, enabled: Boolean) {
        btnStar.setImageResource(if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
        btnStar.alpha = if (enabled) 1.0f else 0.45f
    }

    private fun updateQuickAmountChips() {
        val current = UssdCodeBuilder.normalizeAmount(etAmount.text.toString())
        for ((value, chip) in quickAmountChips) {
            val selected = current == value
            chip.setBackgroundResource(if (selected) R.drawable.bg_pill_selected else R.drawable.bg_pill)
            chip.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.brand_red else R.color.text_primary
                )
            )
        }
    }

    private fun updatePreview() {
        val phoneResult = EgyptianPhoneParser.parse(etPhone.text.toString())
        val phonePart = when (phoneResult) {
            is PhoneParseResult.Valid -> phoneResult.normalized
            is PhoneParseResult.Incomplete -> phoneResult.digits
            else -> ""
        }
        val amountResult = UssdCodeBuilder.validateAmount(etAmount.text.toString())
        val amountPart = (amountResult as? AmountResult.Valid)?.normalized.orEmpty()
        tvCodePreview.text = UssdCodeBuilder.buildPreviewCode(phonePart, amountPart)
    }

    private fun reloadContactsAndRender() {
        contactsState = store.load()
        renderLists()
        updatePhoneUi()
        updateQuickAmountChips()
        updatePreview()
    }

    private fun onContactsStateMutated(favoritesChanged: Boolean) {
        renderLists()
        updatePhoneUi()
        if (favoritesChanged) {
            onFavoritesMutatedHook?.invoke(this, contactsState.favorites)
        }
    }

    private fun renderLists() {
        val inflater = LayoutInflater.from(this)

        containerFavorites.removeAllViews()
        tvEmptyFavorites.visibility = if (contactsState.favorites.isEmpty()) View.VISIBLE else View.GONE
        for (fav in contactsState.favorites) {
            val row = inflater.inflate(R.layout.item_favorite, containerFavorites, false)
            val title = row.findViewById<TextView>(R.id.tvFavTitle)
            val number = row.findViewById<TextView>(R.id.tvFavNumber)
            val carrierBadge = row.findViewById<TextView>(R.id.tvFavCarrier)

            val formatted = EgyptianPhoneParser.formatForDisplay(fav.number)
            if (fav.label.isNotEmpty()) {
                title.text = fav.label
                number.text = formatted
                number.visibility = View.VISIBLE
            } else {
                title.text = formatted
                title.textDirection = View.TEXT_DIRECTION_LTR
                number.visibility = View.GONE
            }

            val carrier = EgyptianPhoneParser.carrierForPrefix(fav.number)
            if (carrier != null) {
                applyCarrierBadge(carrierBadge, carrier)
                carrierBadge.visibility = View.VISIBLE
            } else {
                carrierBadge.visibility = View.GONE
            }

            row.setOnClickListener {
                attachLabel(fav.number, fav.label)
                setPhoneTextProgrammatically(fav.number)
                tvAmountError.visibility = View.GONE
                focusAmountWithKeyboard()
            }
            row.setOnLongClickListener {
                showFavoriteOptionsDialog(fav)
                true
            }
            containerFavorites.addView(row)
        }

        containerRecents.removeAllViews()
        val hasRecents = contactsState.recents.isNotEmpty()
        tvEmptyRecents.visibility = if (hasRecents) View.GONE else View.VISIBLE
        btnClearRecents.visibility = if (hasRecents) View.VISIBLE else View.GONE
        for (rec in contactsState.recents) {
            val row = inflater.inflate(R.layout.item_recent, containerRecents, false)
            val title = row.findViewById<TextView>(R.id.tvRecTitle)
            val sub = row.findViewById<TextView>(R.id.tvRecSub)
            val pill = row.findViewById<TextView>(R.id.btnLastAmountPill)
            val star = row.findViewById<ImageButton>(R.id.btnRecStar)

            val formatted = EgyptianPhoneParser.formatForDisplay(rec.number)
            if (rec.label.isNotEmpty()) {
                title.text = rec.label
                sub.text = formatted
            } else {
                title.text = formatted
                title.textDirection = View.TEXT_DIRECTION_LTR
                val carrier = EgyptianPhoneParser.carrierForPrefix(rec.number)
                sub.text = carrier?.let { carrierName(it) }.orEmpty()
            }

            // Safety rule: tapping Recent fills phone number ONLY.
            row.setOnClickListener {
                attachLabel(rec.number, rec.label)
                setPhoneTextProgrammatically(rec.number)
                tvAmountError.visibility = View.GONE
                focusAmountWithKeyboard()
            }

            if (!rec.lastAmount.isNullOrBlank()) {
                pill.text = getString(R.string.amount_pill_format, rec.lastAmount)
                pill.visibility = View.VISIBLE
                pill.setOnClickListener {
                    attachLabel(rec.number, rec.label)
                    setPhoneTextProgrammatically(rec.number)
                    setAmountTextProgrammatically(rec.lastAmount)
                    tvAmountError.visibility = View.GONE
                    updateQuickAmountChips()
                    updatePreview()
                }
            } else {
                pill.visibility = View.GONE
            }

            val isFav = ContactsStateReducer.isFavorite(contactsState, rec.number)
            star.setImageResource(if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
            star.setOnClickListener {
                if (ContactsStateReducer.isFavorite(contactsState, rec.number)) {
                    contactsState = store.removeFavorite(rec.number)
                    onContactsStateMutated(favoritesChanged = true)
                    showToast(getString(R.string.toast_favorite_removed))
                } else {
                    showFavoriteLabelDialog(
                        title = getString(R.string.dialog_favorite_title),
                        initialLabel = rec.label,
                        number = rec.number
                    )
                }
            }
            containerRecents.addView(row)
        }
    }

    private fun showFavoriteOptionsDialog(fav: SavedContact) {
        val options = arrayOf(getString(R.string.dialog_rename), getString(R.string.dialog_remove))
        AlertDialog.Builder(this)
            .setTitle(fav.label.ifEmpty { EgyptianPhoneParser.formatForDisplay(fav.number) })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showFavoriteLabelDialog(
                        title = getString(R.string.dialog_rename_title),
                        initialLabel = fav.label,
                        number = fav.number
                    )
                    1 -> {
                        contactsState = store.removeFavorite(fav.number)
                        onContactsStateMutated(favoritesChanged = true)
                        showToast(getString(R.string.toast_favorite_removed))
                    }
                }
            }
            .show()
    }

    private fun applyCarrierBadge(badge: TextView, carrier: EgyptianCarrier) {
        badge.text = carrierName(carrier)
        if (carrier == EgyptianCarrier.VODAFONE) {
            badge.setBackgroundResource(R.drawable.bg_badge_vodafone)
            badge.setTextColor(ContextCompat.getColor(this, R.color.brand_red))
        } else {
            badge.setBackgroundResource(R.drawable.bg_badge_other)
            badge.setTextColor(ContextCompat.getColor(this, R.color.badge_other_text))
        }
    }

    private fun carrierName(carrier: EgyptianCarrier): String = when (carrier) {
        EgyptianCarrier.VODAFONE -> getString(R.string.carrier_vodafone)
        EgyptianCarrier.E_AND -> getString(R.string.carrier_e_and)
        EgyptianCarrier.ORANGE -> getString(R.string.carrier_orange)
        EgyptianCarrier.WE -> getString(R.string.carrier_we)
    }

    private fun focusAmountWithKeyboard() {
        etAmount.requestFocus()
        etAmount.setSelection(etAmount.text.length)
        showKeyboard(etAmount)
    }

    private fun showKeyboard(target: View) {
        target.post {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_PREFILL_NUMBER = "extra_prefill_number"
        const val EXTRA_PREFILL_LABEL = "extra_prefill_label"
        const val EXTRA_FOCUS_PHONE = "extra_focus_phone"

        internal var onFavoritesMutatedHook: ((Context, List<SavedContact>) -> Unit)? = null
    }
}
```

- [ ] **Step 4: Register `MainActivity` in `AndroidManifest.xml` (temporarily before Task 7 adds Widget/Tile) and compile**

Update `app/src/main/AndroidManifest.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
        android:allowBackup="false"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.CashQuick">

        <activity
            android:name=".ui.MainActivity"
            android:exported="true"
            android:launchMode="singleTop"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <intent-filter android:label="@string/share_label">
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
        </activity>

    </application>

</manifest>
```

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/res/layout/ app/src/main/java/com/cashquick/ussd/ui/ app/src/main/AndroidManifest.xml
git commit -m "feat: implement minimal rounded MainActivity, layouts, and smart input filters"
```

---

### Task 7: Home Screen Widget (Adaptive 4×1 / 4×2), App Shortcuts & Quick Settings Tile

**Files:**
- Create: `app/src/main/res/layout/widget_quick_transfer_compact.xml`
- Create: `app/src/main/res/layout/widget_quick_transfer_expanded.xml`
- Create: `app/src/main/res/xml/quick_transfer_widget_info.xml`
- Create: `app/src/main/res/xml/shortcuts.xml`
- Create: `app/src/main/java/com/cashquick/ussd/integration/QuickTransferWidgetProvider.kt`
- Create: `app/src/main/java/com/cashquick/ussd/integration/AppShortcutManager.kt`
- Create: `app/src/main/java/com/cashquick/ussd/integration/QuickTransferTileService.kt`
- Modify: `app/src/main/java/com/cashquick/ussd/ui/MainActivity.kt` (wire Widget & AppShortcut refresh)
- Modify: `app/src/main/AndroidManifest.xml` (declare Widget receiver, Quick Settings Tile, static shortcuts)

**Interfaces:**
- Consumes: `ContactsStore`, `SavedContact`, `MainActivity.EXTRA_PREFILL_NUMBER`, `MainActivity.EXTRA_PREFILL_LABEL`, `MainActivity.EXTRA_FOCUS_PHONE`
- Produces:
  - `QuickTransferWidgetProvider.refreshAll(context: Context)`
  - `AppShortcutManager.syncFavorites(context: Context, favorites: List<SavedContact>)`
  - `QuickTransferTileService` (API 24+ Quick Settings Tile)

- [ ] **Step 1: Create Widget layouts (`4×1` compact and `4×2` expanded), widget metadata XML, and static shortcuts XML**

Create `app/src/main/res/layout/widget_quick_transfer_compact.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:background="@drawable/bg_widget"
    android:gravity="center_vertical"
    android:layoutDirection="rtl"
    android:orientation="horizontal"
    android:padding="8dp">

    <TextView
        android:id="@+id/widgetBtnNew"
        android:layout_width="wrap_content"
        android:layout_height="38dp"
        android:background="@drawable/bg_widget_btn_primary"
        android:gravity="center"
        android:maxLines="1"
        android:paddingStart="12dp"
        android:paddingEnd="12dp"
        android:text="@string/widget_new_transfer"
        android:textColor="@color/text_on_primary"
        android:textSize="12sp"
        android:textStyle="bold" />

    <TextView
        android:id="@+id/widgetEmptyHint"
        android:layout_width="0dp"
        android:layout_height="38dp"
        android:layout_marginStart="6dp"
        android:layout_weight="1"
        android:background="@drawable/bg_widget_chip"
        android:ellipsize="end"
        android:gravity="center"
        android:maxLines="1"
        android:paddingStart="10dp"
        android:paddingEnd="10dp"
        android:text="@string/widget_empty_hint"
        android:textColor="@color/text_secondary"
        android:textSize="12sp"
        android:visibility="gone" />

    <TextView
        android:id="@+id/widgetFav1"
        android:layout_width="0dp"
        android:layout_height="38dp"
        android:layout_marginStart="6dp"
        android:layout_weight="1"
        android:background="@drawable/bg_widget_chip"
        android:ellipsize="end"
        android:gravity="center"
        android:maxLines="1"
        android:paddingStart="8dp"
        android:paddingEnd="8dp"
        android:textColor="@color/text_primary"
        android:textSize="12sp"
        android:textStyle="bold"
        android:visibility="gone" />

    <TextView
        android:id="@+id/widgetFav2"
        android:layout_width="0dp"
        android:layout_height="38dp"
        android:layout_marginStart="6dp"
        android:layout_weight="1"
        android:background="@drawable/bg_widget_chip"
        android:ellipsize="end"
        android:gravity="center"
        android:maxLines="1"
        android:paddingStart="8dp"
        android:paddingEnd="8dp"
        android:textColor="@color/text_primary"
        android:textSize="12sp"
        android:textStyle="bold"
        android:visibility="gone" />

    <TextView
        android:id="@+id/widgetFav3"
        android:layout_width="0dp"
        android:layout_height="38dp"
        android:layout_marginStart="6dp"
        android:layout_weight="1"
        android:background="@drawable/bg_widget_chip"
        android:ellipsize="end"
        android:gravity="center"
        android:maxLines="1"
        android:paddingStart="8dp"
        android:paddingEnd="8dp"
        android:textColor="@color/text_primary"
        android:textSize="12sp"
        android:textStyle="bold"
        android:visibility="gone" />
</LinearLayout>
```

Create `app/src/main/res/layout/widget_quick_transfer_expanded.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:background="@drawable/bg_widget"
    android:layoutDirection="rtl"
    android:orientation="vertical"
    android:padding="12dp">

    <!-- Header Row -->
    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:gravity="center_vertical"
        android:orientation="horizontal"
        android:paddingBottom="8dp">

        <TextView
            android:layout_width="0dp"
            android:layout_height="wrap_content"
            android:layout_weight="1"
            android:text="@string/app_name"
            android:textColor="@color/text_primary"
            android:textSize="14sp"
            android:textStyle="bold" />

        <TextView
            android:id="@+id/widgetBtnNew"
            android:layout_width="wrap_content"
            android:layout_height="32dp"
            android:background="@drawable/bg_widget_btn_primary"
            android:gravity="center"
            android:paddingStart="12dp"
            android:paddingEnd="12dp"
            android:text="@string/widget_new_transfer"
            android:textColor="@color/text_on_primary"
            android:textSize="12sp"
            android:textStyle="bold" />
    </LinearLayout>

    <TextView
        android:id="@+id/widgetEmptyHint"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1"
        android:background="@drawable/bg_widget_chip"
        android:gravity="center"
        android:text="@string/widget_empty_hint"
        android:textColor="@color/text_secondary"
        android:textSize="12sp"
        android:visibility="gone" />

    <!-- Row 1 of Favorites (1..3) -->
    <LinearLayout
        android:id="@+id/widgetRow1"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1"
        android:gravity="center_vertical"
        android:orientation="horizontal">

        <TextView
            android:id="@+id/widgetFav1"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:layout_weight="1"
            android:background="@drawable/bg_widget_chip"
            android:ellipsize="end"
            android:gravity="center"
            android:maxLines="1"
            android:paddingStart="8dp"
            android:paddingEnd="8dp"
            android:textColor="@color/text_primary"
            android:textSize="12sp"
            android:textStyle="bold"
            android:visibility="gone" />

        <TextView
            android:id="@+id/widgetFav2"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:layout_marginStart="6dp"
            android:layout_weight="1"
            android:background="@drawable/bg_widget_chip"
            android:ellipsize="end"
            android:gravity="center"
            android:maxLines="1"
            android:paddingStart="8dp"
            android:paddingEnd="8dp"
            android:textColor="@color/text_primary"
            android:textSize="12sp"
            android:textStyle="bold"
            android:visibility="gone" />

        <TextView
            android:id="@+id/widgetFav3"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:layout_marginStart="6dp"
            android:layout_weight="1"
            android:background="@drawable/bg_widget_chip"
            android:ellipsize="end"
            android:gravity="center"
            android:maxLines="1"
            android:paddingStart="8dp"
            android:paddingEnd="8dp"
            android:textColor="@color/text_primary"
            android:textSize="12sp"
            android:textStyle="bold"
            android:visibility="gone" />
    </LinearLayout>

    <!-- Row 2 of Favorites (4..6) -->
    <LinearLayout
        android:id="@+id/widgetRow2"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_marginTop="6dp"
        android:layout_weight="1"
        android:gravity="center_vertical"
        android:orientation="horizontal"
        android:visibility="gone">

        <TextView
            android:id="@+id/widgetFav4"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:layout_weight="1"
            android:background="@drawable/bg_widget_chip"
            android:ellipsize="end"
            android:gravity="center"
            android:maxLines="1"
            android:paddingStart="8dp"
            android:paddingEnd="8dp"
            android:textColor="@color/text_primary"
            android:textSize="12sp"
            android:textStyle="bold"
            android:visibility="gone" />

        <TextView
            android:id="@+id/widgetFav5"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:layout_marginStart="6dp"
            android:layout_weight="1"
            android:background="@drawable/bg_widget_chip"
            android:ellipsize="end"
            android:gravity="center"
            android:maxLines="1"
            android:paddingStart="8dp"
            android:paddingEnd="8dp"
            android:textColor="@color/text_primary"
            android:textSize="12sp"
            android:textStyle="bold"
            android:visibility="gone" />

        <TextView
            android:id="@+id/widgetFav6"
            android:layout_width="0dp"
            android:layout_height="36dp"
            android:layout_marginStart="6dp"
            android:layout_weight="1"
            android:background="@drawable/bg_widget_chip"
            android:ellipsize="end"
            android:gravity="center"
            android:maxLines="1"
            android:paddingStart="8dp"
            android:paddingEnd="8dp"
            android:textColor="@color/text_primary"
            android:textSize="12sp"
            android:textStyle="bold"
            android:visibility="gone" />
    </LinearLayout>
</LinearLayout>
```

Create `app/src/main/res/xml/quick_transfer_widget_info.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:description="@string/widget_description"
    android:initialLayout="@layout/widget_quick_transfer_compact"
    android:minHeight="56dp"
    android:minResizeHeight="56dp"
    android:minResizeWidth="180dp"
    android:minWidth="250dp"
    android:resizeMode="horizontal|vertical"
    android:targetCellHeight="1"
    android:targetCellWidth="4"
    android:updatePeriodMillis="0"
    android:widgetCategory="home_screen" />
```

Create `app/src/main/res/xml/shortcuts.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<shortcuts xmlns:android="http://schemas.android.com/apk/res/android">
    <shortcut
        android:enabled="true"
        android:icon="@mipmap/ic_launcher_round"
        android:shortcutId="new_transfer"
        android:shortcutShortLabel="@string/shortcut_new_transfer">
        <intent
            android:action="android.intent.action.VIEW"
            android:targetClass="com.cashquick.ussd.ui.MainActivity"
            android:targetPackage="com.cashquick.ussd">
            <extra android:name="extra_focus_phone" android:value="true" />
        </intent>
    </shortcut>
</shortcuts>
```

- [ ] **Step 2: Implement `QuickTransferWidgetProvider.kt`, `AppShortcutManager.kt`, and `QuickTransferTileService.kt`**

Create `app/src/main/java/com/cashquick/ussd/integration/QuickTransferWidgetProvider.kt`:
```kotlin
package com.cashquick.ussd.integration

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.cashquick.ussd.R
import com.cashquick.ussd.data.ContactsStore
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.ui.MainActivity

class QuickTransferWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val favorites = ContactsStore(context).load().favorites
        for (widgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(widgetId)
            updateSingleWidget(context, appWidgetManager, widgetId, options, favorites)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val favorites = ContactsStore(context).load().favorites
        updateSingleWidget(context, appWidgetManager, appWidgetId, newOptions, favorites)
    }

    companion object {
        private const val EXPANDED_HEIGHT_DP = 100
        private const val REQ_NEW_TRANSFER = 1000
        private const val REQ_FAV_BASE = 2000

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, QuickTransferWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            val favorites = ContactsStore(context).load().favorites
            for (id in ids) {
                updateSingleWidget(context, manager, id, manager.getAppWidgetOptions(id), favorites)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            options: Bundle,
            favorites: List<SavedContact>
        ) {
            val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56)
            val isExpanded = minHeightDp >= EXPANDED_HEIGHT_DP
            val layoutId = if (isExpanded) {
                R.layout.widget_quick_transfer_expanded
            } else {
                R.layout.widget_quick_transfer_compact
            }
            val views = RemoteViews(context.packageName, layoutId)

            val newIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_FOCUS_PHONE, true)
            }
            val newPending = PendingIntent.getActivity(
                context,
                REQ_NEW_TRANSFER,
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetBtnNew, newPending)
            views.setOnClickPendingIntent(R.id.widgetEmptyHint, newPending)

            val slotIds = if (isExpanded) {
                intArrayOf(
                    R.id.widgetFav1, R.id.widgetFav2, R.id.widgetFav3,
                    R.id.widgetFav4, R.id.widgetFav5, R.id.widgetFav6
                )
            } else {
                intArrayOf(R.id.widgetFav1, R.id.widgetFav2, R.id.widgetFav3)
            }

            if (favorites.isEmpty()) {
                views.setViewVisibility(R.id.widgetEmptyHint, View.VISIBLE)
                if (isExpanded) {
                    views.setViewVisibility(R.id.widgetRow1, View.GONE)
                    views.setViewVisibility(R.id.widgetRow2, View.GONE)
                }
                for (slotId in slotIds) {
                    views.setViewVisibility(slotId, View.GONE)
                }
            } else {
                views.setViewVisibility(R.id.widgetEmptyHint, View.GONE)
                if (isExpanded) {
                    views.setViewVisibility(R.id.widgetRow1, View.VISIBLE)
                    views.setViewVisibility(R.id.widgetRow2, if (favorites.size > 3) View.VISIBLE else View.GONE)
                }
                for (index in slotIds.indices) {
                    val slotId = slotIds[index]
                    if (index < favorites.size) {
                        val fav = favorites[index]
                        views.setViewVisibility(slotId, View.VISIBLE)
                        views.setTextViewText(slotId, displayChipTitle(fav))
                        val favIntent = Intent(context, MainActivity::class.java).apply {
                            action = "com.cashquick.ussd.ACTION_WIDGET_FAV_$index"
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(MainActivity.EXTRA_PREFILL_NUMBER, fav.number)
                            putExtra(MainActivity.EXTRA_PREFILL_LABEL, fav.label)
                        }
                        val favPending = PendingIntent.getActivity(
                            context,
                            REQ_FAV_BASE + index,
                            favIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(slotId, favPending)
                    } else {
                        views.setViewVisibility(slotId, View.GONE)
                    }
                }
            }

            manager.updateAppWidget(widgetId, views)
        }

        private fun displayChipTitle(fav: SavedContact): String {
            if (fav.label.isNotBlank()) return fav.label
            return ".." + fav.number.takeLast(4)
        }
    }
}
```

Create `app/src/main/java/com/cashquick/ussd/integration/AppShortcutManager.kt`:
```kotlin
package com.cashquick.ussd.integration

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.ui.MainActivity

object AppShortcutManager {

    private const val MAX_DYNAMIC_FAVORITES = 3

    fun syncFavorites(context: Context, favorites: List<SavedContact>) {
        val shortcuts = favorites.take(MAX_DYNAMIC_FAVORITES).mapIndexed { index, fav ->
            val shortLabel = fav.label.ifBlank { EgyptianPhoneParser.formatForDisplay(fav.number) }
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(MainActivity.EXTRA_PREFILL_NUMBER, fav.number)
                putExtra(MainActivity.EXTRA_PREFILL_LABEL, fav.label)
            }
            ShortcutInfoCompat.Builder(context, "fav_${fav.number}")
                .setShortLabel(shortLabel)
                .setLongLabel(shortLabel)
                .setRank(index)
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher_round))
                .setIntent(launchIntent)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }
}
```

Create `app/src/main/java/com/cashquick/ussd/integration/QuickTransferTileService.kt`:
```kotlin
package com.cashquick.ussd.integration

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.cashquick.ussd.ui.MainActivity

@RequiresApi(Build.VERSION_CODES.N)
class QuickTransferTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_FOCUS_PHONE, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                TILE_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        private const val TILE_REQUEST_CODE = 3001
    }
}
```

- [ ] **Step 3: Wire `QuickTransferWidgetProvider.refreshAll` and `AppShortcutManager.syncFavorites` in `MainActivity.kt` and update `AndroidManifest.xml`**

In `app/src/main/java/com/cashquick/ussd/ui/MainActivity.kt`, add imports:
```kotlin
import com.cashquick.ussd.integration.AppShortcutManager
import com.cashquick.ussd.integration.QuickTransferWidgetProvider
```
And replace `onContactsStateMutated`:
```kotlin
    private fun onContactsStateMutated(favoritesChanged: Boolean) {
        renderLists()
        updatePhoneUi()
        if (favoritesChanged) {
            QuickTransferWidgetProvider.refreshAll(this)
            AppShortcutManager.syncFavorites(this, contactsState.favorites)
        }
    }
```
And in `onCreate` right after `reloadContactsAndRender()`, call:
```kotlin
        AppShortcutManager.syncFavorites(this, contactsState.favorites)
```
(Remove the unused `onFavoritesMutatedHook` companion property.)

Update `app/src/main/AndroidManifest.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
        android:allowBackup="false"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.CashQuick">

        <activity
            android:name=".ui.MainActivity"
            android:exported="true"
            android:launchMode="singleTop"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <intent-filter android:label="@string/share_label">
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
            <meta-data
                android:name="android.app.shortcuts"
                android:resource="@xml/shortcuts" />
        </activity>

        <receiver
            android:name=".integration.QuickTransferWidgetProvider"
            android:exported="true">
            <intent-filter>
                <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
            </intent-filter>
            <meta-data
                android:name="android.appwidget.provider"
                android:resource="@xml/quick_transfer_widget_info" />
        </receiver>

        <service
            android:name=".integration.QuickTransferTileService"
            android:exported="true"
            android:icon="@drawable/ic_quick_tile"
            android:label="@string/tile_label"
            android:permission="android.permission.BIND_QUICK_SETTINGS_TILE">
            <intent-filter>
                <action android:name="android.service.quicksettings.action.QS_TILE" />
            </intent-filter>
        </service>

    </application>

</manifest>
```

- [ ] **Step 4: Build debug APK and run full unit test suite**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/res/layout/widget_quick_transfer_compact.xml app/src/main/res/layout/widget_quick_transfer_expanded.xml app/src/main/res/xml/ app/src/main/java/com/cashquick/ussd/integration/ app/src/main/java/com/cashquick/ussd/ui/MainActivity.kt app/src/main/AndroidManifest.xml
git commit -m "feat: add adaptive 4x1/4x2 widget, dynamic app shortcuts, and Quick Settings tile"
```

---

### Task 8: Release Minified APK Build, Permission/Size Audit & Device Verification

**Files:**
- Verify output: `app/build/outputs/apk/release/app-release.apk`
- Verify output: `app/build/outputs/apk/debug/app-debug.apk`

**Interfaces:**
- Consumes: Complete Android project from Tasks 1–7, `aapt2`, `adb`
- Produces: Verified R8-minified, install-ready APK (`< 2.5 MB`, zero sensitive permissions) and test report

- [ ] **Step 1: Run full unit test suite and build R8-minified release APK**

Run:
```bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-21.jdk/Contents/Home
./gradlew :app:testDebugUnitTest :app:assembleRelease
```
Expected: `BUILD SUCCESSFUL`, all unit tests pass, `app/build/outputs/apk/release/app-release.apk` exists.

- [ ] **Step 2: Audit APK size and permissions via `aapt2`**

Run:
```bash
APK="app/build/outputs/apk/release/app-release.apk"
AAPT2="$HOME/Library/Android/sdk/build-tools/35.0.0/aapt2"
ls -lh "$APK"
"$AAPT2" dump permissions "$APK"
"$AAPT2" dump badging "$APK" | head -n 20
```
Expected:
- File size `< 2.5 MB` (typically ~1.0–1.8 MB)
- `uses-permission` output contains **NO** `android.permission.INTERNET`, **NO** `android.permission.CALL_PHONE`, and **NO** `android.permission.READ_CONTACTS`
- `package: name='com.cashquick.ussd'` and `application-label:'كاش سريع'`

- [ ] **Step 3: Check for connected Android device/emulator via `adb` (install & launch smoke test if present)**

Run:
```bash
adb devices
```
If a device is listed as `device`:
```bash
adb install -r "app/build/outputs/apk/release/app-release.apk"
adb shell am start -n com.cashquick.ussd/.ui.MainActivity
```
Expected: App installs cleanly and launches without crash in `adb logcat`. (If no device is connected, report the exact path to `app/build/outputs/apk/release/app-release.apk` along with the short manual QA checklist.)
