package com.cashquick.ussd.data

import android.content.Context
import com.cashquick.ussd.domain.UpdateManifest
import com.cashquick.ussd.domain.UpdateMode
import com.cashquick.ussd.domain.UpdatePolicy

class UpdateStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getMode(): UpdateMode = UpdateMode.fromStorage(prefs.getString(KEY_MODE, null))

    @Synchronized
    fun setMode(mode: UpdateMode) {
        prefs.edit().putString(KEY_MODE, mode.storageValue).apply()
    }

    @Synchronized
    fun getLastCheckedAtMs(): Long = prefs.getLong(KEY_LAST_CHECKED_AT_MS, 0L)

    @Synchronized
    fun setLastCheckedAtMs(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_CHECKED_AT_MS, epochMs).apply()
    }

    @Synchronized
    fun getLastNotifiedVersionCode(): Int = prefs.getInt(KEY_LAST_NOTIFIED_VERSION, 0)

    @Synchronized
    fun setLastNotifiedVersionCode(versionCode: Int) {
        prefs.edit().putInt(KEY_LAST_NOTIFIED_VERSION, versionCode).apply()
    }

    @Synchronized
    fun getDownloadedVersionCode(): Int = prefs.getInt(KEY_DOWNLOADED_VERSION, 0)

    @Synchronized
    fun setDownloadedVersionCode(versionCode: Int) {
        prefs.edit().putInt(KEY_DOWNLOADED_VERSION, versionCode).apply()
    }

    @Synchronized
    fun getCachedManifest(): UpdateManifest? =
        UpdatePolicy.parseManifest(prefs.getString(KEY_CACHED_MANIFEST, null))

    @Synchronized
    fun setCachedManifest(manifest: UpdateManifest?) {
        if (manifest == null) {
            prefs.edit().remove(KEY_CACHED_MANIFEST).apply()
        } else {
            prefs.edit().putString(KEY_CACHED_MANIFEST, UpdatePolicy.manifestToJson(manifest)).apply()
        }
    }

    @Synchronized
    fun clearDownloadedState() {
        prefs.edit()
            .remove(KEY_DOWNLOADED_VERSION)
            .apply()
    }

    @Synchronized
    fun getLastSilentInstallAttemptVersionCode(): Int =
        prefs.getInt(KEY_LAST_SILENT_ATTEMPT_VERSION, 0)

    @Synchronized
    fun setLastSilentInstallAttemptVersionCode(versionCode: Int) {
        prefs.edit().putInt(KEY_LAST_SILENT_ATTEMPT_VERSION, versionCode).apply()
    }

    @Synchronized
    fun getPendingInstallVersionCode(): Int =
        prefs.getInt(KEY_PENDING_INSTALL_VERSION, 0)

    @Synchronized
    fun setPendingInstallVersionCode(versionCode: Int) {
        prefs.edit().putInt(KEY_PENDING_INSTALL_VERSION, versionCode).apply()
    }

    @Synchronized
    fun clearPendingInstallState() {
        prefs.edit()
            .remove(KEY_PENDING_INSTALL_VERSION)
            .remove(KEY_LAST_SILENT_ATTEMPT_VERSION)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "cash_quick_update"
        private const val KEY_MODE = "update_mode"
        private const val KEY_LAST_CHECKED_AT_MS = "last_checked_at_ms"
        private const val KEY_LAST_NOTIFIED_VERSION = "last_notified_version_code"
        private const val KEY_DOWNLOADED_VERSION = "downloaded_version_code"
        private const val KEY_CACHED_MANIFEST = "cached_manifest_json"
        private const val KEY_LAST_SILENT_ATTEMPT_VERSION = "last_silent_attempt_version_code"
        private const val KEY_PENDING_INSTALL_VERSION = "pending_install_version_code"
    }
}
