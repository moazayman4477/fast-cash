package com.cashquick.ussd.domain

import org.json.JSONObject
import java.net.URI
import java.util.Locale

object UpdatePolicy {

    const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
    const val MIN_SILENT_UPDATE_SDK = 31
    val ALLOWED_APK_HOSTS: Set<String> = setOf("fast-cash-dy6.pages.dev")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun parseManifest(raw: String?): UpdateManifest? {
        if (raw.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(raw)
            val versionCode = obj.optInt("versionCode", 0)
            val versionName = obj.optString("versionName", "").trim()
            val apkUrl = obj.optString("apkUrl", "").trim()
            val sha256 = obj.optString("sha256", "").trim().lowercase(Locale.ROOT)
            val sizeBytes = obj.optLong("sizeBytes", 0L)
            val releaseNotesAr = obj.optString("releaseNotesAr", "").trim()
            val releasedAt = obj.optString("releasedAt", "").trim()

            if (versionCode <= 0 || versionName.isEmpty()) return null
            if (!isAllowedHttpsUrl(apkUrl)) return null
            if (!SHA256_REGEX.matches(sha256)) return null
            if (sizeBytes < 0L) return null

            UpdateManifest(
                versionCode = versionCode,
                versionName = versionName,
                apkUrl = apkUrl,
                sha256 = sha256,
                sizeBytes = sizeBytes,
                releaseNotesAr = releaseNotesAr,
                releasedAt = releasedAt
            )
        } catch (_: Exception) {
            null
        }
    }

    fun manifestToJson(manifest: UpdateManifest): String {
        return JSONObject()
            .put("versionCode", manifest.versionCode)
            .put("versionName", manifest.versionName)
            .put("apkUrl", manifest.apkUrl)
            .put("sha256", manifest.sha256.lowercase(Locale.ROOT))
            .put("sizeBytes", manifest.sizeBytes)
            .put("releaseNotesAr", manifest.releaseNotesAr)
            .put("releasedAt", manifest.releasedAt)
            .toString()
    }

    fun isAllowedHttpsUrl(url: String): Boolean {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            val host = uri.host?.lowercase(Locale.ROOT)
            scheme == "https" && host != null && host in ALLOWED_APK_HOSTS && uri.userInfo == null
        } catch (_: Exception) {
            false
        }
    }

    fun isUpdateAvailable(currentVersionCode: Int, manifest: UpdateManifest): Boolean {
        return manifest.versionCode > currentVersionCode
    }

    fun shouldAutoCheck(
        lastCheckedAtMs: Long,
        nowMs: Long,
        intervalMs: Long = AUTO_CHECK_INTERVAL_MS
    ): Boolean {
        if (lastCheckedAtMs <= 0L) return true
        if (nowMs < lastCheckedAtMs) return true
        return (nowMs - lastCheckedAtMs) >= intervalMs
    }

    fun shouldNotify(lastNotifiedVersionCode: Int, targetVersionCode: Int): Boolean {
        return targetVersionCode > 0 && targetVersionCode > lastNotifiedVersionCode
    }

    fun canAttemptSilentInstall(
        sdkInt: Int,
        canRequestPackageInstalls: Boolean,
        mode: UpdateMode,
        isAppInForeground: Boolean,
        targetVersionCode: Int,
        lastSilentAttemptVersionCode: Int
    ): Boolean {
        return sdkInt >= MIN_SILENT_UPDATE_SDK &&
            canRequestPackageInstalls &&
            mode == UpdateMode.AUTO_DOWNLOAD &&
            !isAppInForeground &&
            targetVersionCode > 0 &&
            targetVersionCode != lastSilentAttemptVersionCode
    }

    fun isExpectedSha256(computedHex: String, expectedHex: String): Boolean {
        val a = computedHex.trim().lowercase(Locale.ROOT)
        val b = expectedHex.trim().lowercase(Locale.ROOT)
        if (!SHA256_REGEX.matches(a) || !SHA256_REGEX.matches(b)) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}
