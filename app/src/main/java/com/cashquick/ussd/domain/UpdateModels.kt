package com.cashquick.ussd.domain

enum class UpdateMode(val storageValue: String, val analyticsValue: String) {
    AUTO_DOWNLOAD("auto_download", "auto_download"),
    NOTIFY_ONLY("notify_only", "notify_only");

    companion object {
        fun fromStorage(value: String?): UpdateMode =
            entries.firstOrNull { it.storageValue == value } ?: AUTO_DOWNLOAD
    }
}

enum class UpdatePhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    AVAILABLE,
    DOWNLOADING,
    READY_TO_INSTALL,
    INSTALLING,
    ERROR
}

data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val releaseNotesAr: String,
    val releasedAt: String
)

data class UpdateState(
    val mode: UpdateMode = UpdateMode.AUTO_DOWNLOAD,
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val lastCheckedAtMs: Long = 0L,
    val lastNotifiedVersionCode: Int = 0,
    val remoteManifest: UpdateManifest? = null,
    val downloadedVersionCode: Int = 0,
    val downloadProgressPct: Int = 0,
    val errorMessage: String? = null
)
