package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {

    private val validHash = "a".repeat(64)

    private fun validJson(
        versionCode: Int = 3,
        apkUrl: String = "https://fast-cash-dy6.pages.dev/FastCash.apk?v=3",
        sha256: String = validHash
    ): String = """
        {
          "versionCode": $versionCode,
          "versionName": "1.2.0",
          "apkUrl": "$apkUrl",
          "sha256": "$sha256",
          "sizeBytes": 1245678,
          "releaseNotesAr": "تحسينات في الأداء وإصلاحات بسيطة.",
          "releasedAt": "2026-12-30T15:00:00Z"
        }
    """.trimIndent()

    @Test
    fun parseManifest_acceptsValidManifestAndRoundTrips() {
        val manifest = UpdatePolicy.parseManifest(validJson())
        assertNotNull(manifest)
        assertEquals(3, manifest!!.versionCode)
        assertEquals("1.2.0", manifest.versionName)
        assertEquals(validHash, manifest.sha256)
        assertEquals(1245678L, manifest.sizeBytes)

        val reparsed = UpdatePolicy.parseManifest(UpdatePolicy.manifestToJson(manifest))
        assertEquals(manifest, reparsed)
    }

    @Test
    fun parseManifest_rejectsHttpUntrustedHostInvalidHashAndMalformedJson() {
        assertNull(UpdatePolicy.parseManifest(validJson(apkUrl = "http://fast-cash-dy6.pages.dev/FastCash.apk")))
        assertNull(UpdatePolicy.parseManifest(validJson(apkUrl = "https://evil.example.com/FastCash.apk")))
        assertNull(UpdatePolicy.parseManifest(validJson(apkUrl = "https://user:pass@fast-cash-dy6.pages.dev/FastCash.apk")))
        assertNull(UpdatePolicy.parseManifest(validJson(sha256 = "not-a-hash")))
        assertNull(UpdatePolicy.parseManifest(validJson(versionCode = 0)))
        assertNull(UpdatePolicy.parseManifest("{broken"))
        assertNull(UpdatePolicy.parseManifest(null))
    }

    @Test
    fun isUpdateAvailable_comparesVersionCodes() {
        val manifest = UpdatePolicy.parseManifest(validJson(versionCode = 3))!!
        assertTrue(UpdatePolicy.isUpdateAvailable(2, manifest))
        assertFalse(UpdatePolicy.isUpdateAvailable(3, manifest))
        assertFalse(UpdatePolicy.isUpdateAvailable(4, manifest))
    }

    @Test
    fun shouldAutoCheck_respectsThrottleWindow() {
        val sixHours = UpdatePolicy.AUTO_CHECK_INTERVAL_MS
        assertTrue(UpdatePolicy.shouldAutoCheck(0L, 1_000L))
        assertFalse(UpdatePolicy.shouldAutoCheck(1_000L, 1_000L + sixHours - 1L))
        assertTrue(UpdatePolicy.shouldAutoCheck(1_000L, 1_000L + sixHours))
        assertTrue(UpdatePolicy.shouldAutoCheck(5_000L, 1_000L))
    }

    @Test
    fun shouldNotify_deduplicatesPerVersionCode() {
        assertTrue(UpdatePolicy.shouldNotify(0, 2))
        assertFalse(UpdatePolicy.shouldNotify(2, 2))
        assertFalse(UpdatePolicy.shouldNotify(3, 2))
        assertTrue(UpdatePolicy.shouldNotify(2, 3))
        assertFalse(UpdatePolicy.shouldNotify(0, 0))
    }

    @Test
    fun isExpectedSha256_matchesCaseInsensitivelyAndRejectsMismatch() {
        assertTrue(UpdatePolicy.isExpectedSha256(validHash.uppercase(), validHash))
        assertFalse(UpdatePolicy.isExpectedSha256("b".repeat(64), validHash))
        assertFalse(UpdatePolicy.isExpectedSha256("short", validHash))
    }

    @Test
    fun parseManifest_preservesMultilineBulletReleaseNotes() {
        val multilineJson = """
            {
              "versionCode": 5,
              "versionName": "1.2.0",
              "apkUrl": "https://fast-cash-dy6.pages.dev/FastCash.apk?v=5",
              "sha256": "$validHash",
              "sizeBytes": 1223838,
              "releaseNotesAr": "تصميم جديد للـ Widget:\n• خانة رقم أعرض\n• مسح الرقم فقط",
              "releasedAt": "2026-12-30T19:53:44Z"
            }
        """.trimIndent()
        val manifest = UpdatePolicy.parseManifest(multilineJson)
        assertNotNull(manifest)
        val expected = "تصميم جديد للـ Widget:\n• خانة رقم أعرض\n• مسح الرقم فقط"
        assertEquals(expected, manifest!!.releaseNotesAr)
        assertEquals(expected, UpdatePolicy.parseManifest(UpdatePolicy.manifestToJson(manifest))!!.releaseNotesAr)
    }

    @Test
    fun canAttemptSilentInstall_enforcesSdkPermissionModeForegroundAndDedup() {
        assertTrue(
            UpdatePolicy.canAttemptSilentInstall(
                sdkInt = 31,
                canRequestPackageInstalls = true,
                mode = UpdateMode.AUTO_DOWNLOAD,
                isAppInForeground = false,
                targetVersionCode = 6,
                lastSilentAttemptVersionCode = 5
            )
        )
        assertFalse(
            UpdatePolicy.canAttemptSilentInstall(
                sdkInt = 30,
                canRequestPackageInstalls = true,
                mode = UpdateMode.AUTO_DOWNLOAD,
                isAppInForeground = false,
                targetVersionCode = 6,
                lastSilentAttemptVersionCode = 0
            )
        )
        assertFalse(
            UpdatePolicy.canAttemptSilentInstall(
                sdkInt = 34,
                canRequestPackageInstalls = false,
                mode = UpdateMode.AUTO_DOWNLOAD,
                isAppInForeground = false,
                targetVersionCode = 6,
                lastSilentAttemptVersionCode = 0
            )
        )
        assertFalse(
            UpdatePolicy.canAttemptSilentInstall(
                sdkInt = 34,
                canRequestPackageInstalls = true,
                mode = UpdateMode.NOTIFY_ONLY,
                isAppInForeground = false,
                targetVersionCode = 6,
                lastSilentAttemptVersionCode = 0
            )
        )
        assertFalse(
            UpdatePolicy.canAttemptSilentInstall(
                sdkInt = 34,
                canRequestPackageInstalls = true,
                mode = UpdateMode.AUTO_DOWNLOAD,
                isAppInForeground = true,
                targetVersionCode = 6,
                lastSilentAttemptVersionCode = 0
            )
        )
        assertFalse(
            UpdatePolicy.canAttemptSilentInstall(
                sdkInt = 34,
                canRequestPackageInstalls = true,
                mode = UpdateMode.AUTO_DOWNLOAD,
                isAppInForeground = false,
                targetVersionCode = 6,
                lastSilentAttemptVersionCode = 6
            )
        )
    }
}
