package com.cashquick.ussd.update

import android.app.Activity
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import com.cashquick.ussd.BuildConfig
import com.cashquick.ussd.R
import com.cashquick.ussd.analytics.PostHogClient
import com.cashquick.ussd.data.UpdateStore
import com.cashquick.ussd.domain.UpdateManifest
import com.cashquick.ussd.domain.UpdateMode
import com.cashquick.ussd.domain.UpdatePhase
import com.cashquick.ussd.domain.UpdatePolicy
import com.cashquick.ussd.domain.UpdateState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

sealed class InstallLaunchResult {
    data object Launched : InstallLaunchResult()
    data object NeedsUnknownSourcesPermission : InstallLaunchResult()
    data object MissingFile : InstallLaunchResult()
    data object NoInstaller : InstallLaunchResult()
}

object UpdateManager {

    private const val JOB_ID_PERIODIC_CHECK = 4001
    private const val PERIODIC_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val PERIODIC_FLEX_MS = 4L * 60L * 60L * 1000L
    private const val UPDATES_SUBDIR = "updates"
    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val MAX_APK_BYTES = 25 * 1024 * 1024
    private const val MAX_REDIRECTS = 3
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    private val mainHandler = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val startedActivityCount = AtomicInteger(0)
    private val listeners = CopyOnWriteArraySet<(UpdateState) -> Unit>()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FastCash-Updater").apply { isDaemon = true }
    }

    private const val STALE_INSTALL_TIMEOUT_MS = 2L * 60L * 1000L

    @Volatile
    private var currentState = UpdateState()

    @Volatile
    private var activeSessionId = -1

    @Volatile
    private var installStartedAtMs = 0L

    fun onActivityStarted() {
        startedActivityCount.incrementAndGet()
    }

    fun onActivityStopped() {
        startedActivityCount.updateAndGet { count -> if (count > 0) count - 1 else 0 }
    }

    fun isAppInForeground(): Boolean = startedActivityCount.get() > 0

    fun canRequestPackageInstalls(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
    }

    fun supportsSilentSelfUpdate(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun reconcileInstallingState(context: Context) {
        if (currentState.phase != UpdatePhase.INSTALLING) return
        val sessionId = activeSessionId
        val staleByTime = installStartedAtMs == 0L ||
            (System.currentTimeMillis() - installStartedAtMs) > STALE_INSTALL_TIMEOUT_MS
        val sessionAlive = if (sessionId != -1) {
            try {
                context.packageManager.packageInstaller.mySessions.any { it.sessionId == sessionId }
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        if (staleByTime || !sessionAlive) {
            activeSessionId = -1
            installStartedAtMs = 0L
            hydrateState(context)
        }
    }

    fun onPackageReplaced(context: Context) {
        val appContext = context.applicationContext
        val store = UpdateStore(appContext)
        val pendingVersion = store.getPendingInstallVersionCode()
        store.setCachedManifest(null)
        store.clearDownloadedState()
        store.clearPendingInstallState()
        cleanupUpdatesDir(appContext, keepVersionCode = null)
        UpdateNotifier.cancel(appContext)
        activeSessionId = -1
        installStartedAtMs = 0L
        if (pendingVersion == BuildConfig.VERSION_CODE) {
            UpdateNotifier.notifyUpdateInstalled(appContext, BuildConfig.VERSION_NAME)
        }
        hydrateState(appContext)
    }

    fun addListener(listener: (UpdateState) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (UpdateState) -> Unit) {
        listeners.remove(listener)
    }

    fun currentState(context: Context): UpdateState {
        if (currentState.phase == UpdatePhase.IDLE) {
            hydrateState(context)
        }
        return currentState
    }

    fun hasActionableUpdate(context: Context): Boolean {
        val state = currentState(context)
        return state.phase == UpdatePhase.AVAILABLE ||
            state.phase == UpdatePhase.READY_TO_INSTALL
    }

    fun hydrateState(context: Context): UpdateState {
        val appContext = context.applicationContext
        val store = UpdateStore(appContext)
        val cached = store.getCachedManifest()
        val mode = store.getMode()
        val lastChecked = store.getLastCheckedAtMs()
        val lastNotified = store.getLastNotifiedVersionCode()
        val downloadedCode = store.getDownloadedVersionCode()

        val next = if (cached != null && UpdatePolicy.isUpdateAvailable(BuildConfig.VERSION_CODE, cached)) {
            val file = apkFileFor(appContext, cached.versionCode)
            if (downloadedCode == cached.versionCode && file.exists()) {
                UpdateState(
                    mode = mode,
                    phase = UpdatePhase.READY_TO_INSTALL,
                    lastCheckedAtMs = lastChecked,
                    lastNotifiedVersionCode = lastNotified,
                    remoteManifest = cached,
                    downloadedVersionCode = cached.versionCode
                )
            } else {
                UpdateState(
                    mode = mode,
                    phase = UpdatePhase.AVAILABLE,
                    lastCheckedAtMs = lastChecked,
                    lastNotifiedVersionCode = lastNotified,
                    remoteManifest = cached
                )
            }
        } else {
            if (cached != null || downloadedCode > 0) {
                store.setCachedManifest(null)
                store.clearDownloadedState()
                store.clearPendingInstallState()
                cleanupUpdatesDir(appContext, keepVersionCode = null)
                UpdateNotifier.cancel(appContext)
            }
            UpdateState(
                mode = mode,
                phase = if (lastChecked > 0L) UpdatePhase.UP_TO_DATE else UpdatePhase.IDLE,
                lastCheckedAtMs = lastChecked,
                lastNotifiedVersionCode = lastNotified
            )
        }
        publish(next)
        return next
    }

    fun setMode(context: Context, mode: UpdateMode) {
        val appContext = context.applicationContext
        val store = UpdateStore(appContext)
        val previous = store.getMode()
        store.setMode(mode)
        publish(currentState(appContext).copy(mode = mode))
        if (previous != mode) {
            PostHogClient.track(
                appContext,
                "update_mode_changed",
                mapOf("mode" to mode.analyticsValue)
            )
        }
        if (mode == UpdateMode.AUTO_DOWNLOAD) {
            val state = currentState(appContext)
            val manifest = state.remoteManifest
            if (state.phase == UpdatePhase.AVAILABLE && manifest != null) {
                startDownloadAsync(appContext, manifest, auto = true)
            }
        }
    }

    fun schedulePeriodicCheck(context: Context) {
        val appContext = context.applicationContext
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val alreadyScheduled = scheduler.allPendingJobs.any { it.id == JOB_ID_PERIODIC_CHECK }
        if (alreadyScheduled) return

        val component = ComponentName(appContext, UpdateCheckJobService::class.java)
        val builder = JobInfo.Builder(JOB_ID_PERIODIC_CHECK, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            builder.setPeriodic(PERIODIC_INTERVAL_MS, PERIODIC_FLEX_MS)
        } else {
            builder.setPeriodic(PERIODIC_INTERVAL_MS)
        }

        try {
            scheduler.schedule(builder.build())
        } catch (_: Exception) {
            // Best-effort scheduling; foreground checks still run.
        }
    }

    fun checkAsync(context: Context, force: Boolean) {
        val appContext = context.applicationContext
        executor.execute {
            checkBlocking(appContext, force)
        }
    }

    fun checkBlocking(context: Context, force: Boolean) {
        val appContext = context.applicationContext
        val store = UpdateStore(appContext)
        val nowMs = System.currentTimeMillis()
        if (!force && !UpdatePolicy.shouldAutoCheck(store.getLastCheckedAtMs(), nowMs)) {
            return
        }
        if (!busy.compareAndSet(false, true)) return

        try {
            val mode = store.getMode()
            publish(
                currentState(appContext).copy(
                    mode = mode,
                    phase = UpdatePhase.CHECKING,
                    downloadProgressPct = 0,
                    errorMessage = null
                )
            )

            val manifestUrl = BuildConfig.UPDATE_MANIFEST_URL
            val rawManifest = fetchTextHttps(manifestUrl)
            val manifest = UpdatePolicy.parseManifest(rawManifest)
                ?: throw IllegalStateException(appContext.getString(R.string.update_err_generic))

            store.setLastCheckedAtMs(nowMs)

            if (!UpdatePolicy.isUpdateAvailable(BuildConfig.VERSION_CODE, manifest)) {
                store.setCachedManifest(null)
                store.clearDownloadedState()
                store.clearPendingInstallState()
                cleanupUpdatesDir(appContext, keepVersionCode = null)
                UpdateNotifier.cancel(appContext)
                publish(
                    UpdateState(
                        mode = mode,
                        phase = UpdatePhase.UP_TO_DATE,
                        lastCheckedAtMs = nowMs,
                        lastNotifiedVersionCode = store.getLastNotifiedVersionCode()
                    )
                )
                PostHogClient.track(
                    appContext,
                    "update_check_result",
                    mapOf("status" to "up_to_date")
                )
                return
            }

            store.setCachedManifest(manifest)
            PostHogClient.track(
                appContext,
                "update_check_result",
                mapOf(
                    "status" to "available",
                    "remote_version_code" to manifest.versionCode
                )
            )

            val existingApk = apkFileFor(appContext, manifest.versionCode)
            if (store.getDownloadedVersionCode() == manifest.versionCode &&
                existingApk.exists() &&
                verifyApkIntegrity(appContext, existingApk, manifest)
            ) {
                publish(
                    UpdateState(
                        mode = mode,
                        phase = UpdatePhase.READY_TO_INSTALL,
                        lastCheckedAtMs = nowMs,
                        lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                        remoteManifest = manifest,
                        downloadedVersionCode = manifest.versionCode
                    )
                )
                if (!tryBackgroundSilentInstall(appContext, store, manifest, mode)) {
                    maybeNotifyReady(appContext, store, manifest)
                }
                return
            }

            if (mode == UpdateMode.AUTO_DOWNLOAD) {
                downloadAndVerifyInternal(appContext, store, manifest, auto = true)
            } else {
                publish(
                    UpdateState(
                        mode = mode,
                        phase = UpdatePhase.AVAILABLE,
                        lastCheckedAtMs = nowMs,
                        lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                        remoteManifest = manifest
                    )
                )
                maybeNotifyAvailable(appContext, store, manifest)
            }
        } catch (_: Exception) {
            val mode = store.getMode()
            val cached = store.getCachedManifest()
            publish(
                currentState(appContext).copy(
                    mode = mode,
                    phase = if (cached != null && UpdatePolicy.isUpdateAvailable(BuildConfig.VERSION_CODE, cached)) {
                        UpdatePhase.AVAILABLE
                    } else {
                        UpdatePhase.ERROR
                    },
                    errorMessage = appContext.getString(R.string.update_err_network)
                )
            )
            PostHogClient.track(
                appContext,
                "update_check_result",
                mapOf("status" to "error")
            )
        } finally {
            busy.set(false)
        }
    }

    fun startDownloadAsync(context: Context, manifest: UpdateManifest, auto: Boolean) {
        val appContext = context.applicationContext
        executor.execute {
            if (!busy.compareAndSet(false, true)) return@execute
            try {
                downloadAndVerifyInternal(appContext, UpdateStore(appContext), manifest, auto)
            } finally {
                busy.set(false)
            }
        }
    }

    fun launchInstall(
        activity: Activity,
        manifest: UpdateManifest,
        onResult: (InstallLaunchResult) -> Unit
    ) {
        if (!canRequestPackageInstalls(activity)) {
            onResult(InstallLaunchResult.NeedsUnknownSourcesPermission)
            return
        }

        val appContext = activity.applicationContext
        publish(
            currentState(appContext).copy(
                phase = UpdatePhase.INSTALLING,
                remoteManifest = manifest,
                downloadedVersionCode = manifest.versionCode,
                errorMessage = null
            )
        )

        executor.execute {
            val apkFile = apkFileFor(appContext, manifest.versionCode)
            if (!apkFile.exists() || !verifyApkIntegrity(appContext, apkFile, manifest)) {
                apkFile.delete()
                UpdateStore(appContext).clearDownloadedState()
                hydrateState(appContext)
                mainHandler.post { onResult(InstallLaunchResult.MissingFile) }
                return@execute
            }

            if (!canRequestPackageInstalls(appContext)) {
                hydrateState(appContext)
                mainHandler.post { onResult(InstallLaunchResult.NeedsUnknownSourcesPermission) }
                return@execute
            }

            val committed = commitPackageInstallerSession(appContext, apkFile, manifest, userInitiated = true)
            if (committed) {
                PostHogClient.track(
                    appContext,
                    "update_install_prompted",
                    mapOf("target_version_code" to manifest.versionCode)
                )
                mainHandler.post { onResult(InstallLaunchResult.Launched) }
                return@execute
            }

            val legacyResult = launchLegacyInstall(appContext, apkFile, manifest)
            hydrateState(appContext)
            mainHandler.post { onResult(legacyResult) }
        }
    }

    internal fun onInstallNeedsUserAction(
        context: Context,
        versionCode: Int,
        confirmIntent: Intent?,
        userInitiated: Boolean
    ) {
        val appContext = context.applicationContext
        val store = UpdateStore(appContext)
        activeSessionId = -1
        installStartedAtMs = 0L
        val manifest = store.getCachedManifest()?.takeIf {
            versionCode == 0 || it.versionCode == versionCode
        }
        publish(
            UpdateState(
                mode = store.getMode(),
                phase = UpdatePhase.READY_TO_INSTALL,
                lastCheckedAtMs = store.getLastCheckedAtMs(),
                lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                remoteManifest = manifest,
                downloadedVersionCode = manifest?.versionCode ?: versionCode
            )
        )
        if (userInitiated && isAppInForeground() && confirmIntent != null) {
            try {
                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(confirmIntent)
                return
            } catch (_: Exception) {
                // Fall through to notification if launching confirmation fails.
            }
        }
        if (manifest != null && UpdateNotifier.canPostNotifications(appContext)) {
            UpdateNotifier.notifyUpdateReady(appContext, manifest)
            store.setLastNotifiedVersionCode(manifest.versionCode)
        }
    }

    internal fun onInstallSucceeded(context: Context, versionCode: Int) {
        val appContext = context.applicationContext
        activeSessionId = -1
        installStartedAtMs = 0L
        if (versionCode > 0 && versionCode <= BuildConfig.VERSION_CODE) {
            onPackageReplaced(appContext)
        }
    }

    internal fun onInstallAborted(context: Context, versionCode: Int, userInitiated: Boolean) {
        val appContext = context.applicationContext
        val store = UpdateStore(appContext)
        activeSessionId = -1
        installStartedAtMs = 0L
        if (store.getPendingInstallVersionCode() == versionCode) {
            store.setPendingInstallVersionCode(0)
        }
        val manifest = store.getCachedManifest()?.takeIf {
            versionCode == 0 || it.versionCode == versionCode
        }
        publish(
            UpdateState(
                mode = store.getMode(),
                phase = UpdatePhase.READY_TO_INSTALL,
                lastCheckedAtMs = store.getLastCheckedAtMs(),
                lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                remoteManifest = manifest,
                downloadedVersionCode = manifest?.versionCode ?: versionCode
            )
        )
        if (!userInitiated && manifest != null) {
            maybeNotifyReady(appContext, store, manifest)
        }
    }

    internal fun onInstallFailed(context: Context, versionCode: Int, userInitiated: Boolean) {
        val appContext = context.applicationContext
        val store = UpdateStore(appContext)
        activeSessionId = -1
        installStartedAtMs = 0L
        if (store.getPendingInstallVersionCode() == versionCode) {
            store.setPendingInstallVersionCode(0)
        }
        val manifest = store.getCachedManifest()?.takeIf {
            versionCode == 0 || it.versionCode == versionCode
        }
        if (userInitiated) {
            publish(
                UpdateState(
                    mode = store.getMode(),
                    phase = UpdatePhase.ERROR,
                    lastCheckedAtMs = store.getLastCheckedAtMs(),
                    lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                    remoteManifest = manifest,
                    downloadedVersionCode = manifest?.versionCode ?: versionCode,
                    errorMessage = appContext.getString(R.string.update_err_install)
                )
            )
        } else {
            publish(
                UpdateState(
                    mode = store.getMode(),
                    phase = UpdatePhase.READY_TO_INSTALL,
                    lastCheckedAtMs = store.getLastCheckedAtMs(),
                    lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                    remoteManifest = manifest,
                    downloadedVersionCode = manifest?.versionCode ?: versionCode
                )
            )
            if (manifest != null) {
                maybeNotifyReady(appContext, store, manifest)
            }
        }
    }

    private fun tryBackgroundSilentInstall(
        appContext: Context,
        store: UpdateStore,
        manifest: UpdateManifest,
        mode: UpdateMode
    ): Boolean {
        val canAttempt = UpdatePolicy.canAttemptSilentInstall(
            sdkInt = Build.VERSION.SDK_INT,
            canRequestPackageInstalls = canRequestPackageInstalls(appContext),
            mode = mode,
            isAppInForeground = isAppInForeground(),
            targetVersionCode = manifest.versionCode,
            lastSilentAttemptVersionCode = store.getLastSilentInstallAttemptVersionCode()
        )
        if (!canAttempt) return false

        val apkFile = apkFileFor(appContext, manifest.versionCode)
        if (!apkFile.exists()) return false

        val committed = commitPackageInstallerSession(
            appContext = appContext,
            apkFile = apkFile,
            manifest = manifest,
            userInitiated = false
        )
        if (committed) {
            publish(
                UpdateState(
                    mode = mode,
                    phase = UpdatePhase.INSTALLING,
                    lastCheckedAtMs = store.getLastCheckedAtMs(),
                    lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                    remoteManifest = manifest,
                    downloadedVersionCode = manifest.versionCode,
                    downloadProgressPct = 100
                )
            )
            PostHogClient.track(
                appContext,
                "update_install_prompted",
                mapOf("target_version_code" to manifest.versionCode, "auto" to true)
            )
        }
        return committed
    }

    private fun commitPackageInstallerSession(
        appContext: Context,
        apkFile: File,
        manifest: UpdateManifest,
        userInitiated: Boolean
    ): Boolean {
        val store = UpdateStore(appContext)
        val packageInstaller = appContext.packageManager.packageInstaller
        var sessionId = -1
        return try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(appContext.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
                }
            }

            sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)
            try {
                session.openWrite("fastcash_update", 0, apkFile.length()).use { output ->
                    apkFile.inputStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                        }
                    }
                    session.fsync(output)
                }

                val callbackIntent = Intent(appContext, UpdateInstallReceiver::class.java).apply {
                    action = UpdateInstallReceiver.ACTION_INSTALL_RESULT
                    setPackage(appContext.packageName)
                    putExtra(UpdateInstallReceiver.EXTRA_VERSION_CODE, manifest.versionCode)
                    putExtra(UpdateInstallReceiver.EXTRA_USER_INITIATED, userInitiated)
                }
                val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    appContext,
                    sessionId,
                    callbackIntent,
                    piFlags
                )

                store.setPendingInstallVersionCode(manifest.versionCode)
                if (!userInitiated) {
                    store.setLastSilentInstallAttemptVersionCode(manifest.versionCode)
                }
                activeSessionId = sessionId
                installStartedAtMs = System.currentTimeMillis()
                session.commit(pendingIntent.intentSender)
                true
            } finally {
                session.close()
            }
        } catch (_: Exception) {
            if (sessionId != -1) {
                try {
                    packageInstaller.abandonSession(sessionId)
                } catch (_: Exception) {
                    // Best-effort cleanup.
                }
            }
            activeSessionId = -1
            installStartedAtMs = 0L
            if (store.getPendingInstallVersionCode() == manifest.versionCode) {
                store.setPendingInstallVersionCode(0)
            }
            false
        }
    }

    private fun launchLegacyInstall(
        appContext: Context,
        apkFile: File,
        manifest: UpdateManifest
    ): InstallLaunchResult {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(installIntent)
            PostHogClient.track(
                appContext,
                "update_install_prompted",
                mapOf("target_version_code" to manifest.versionCode)
            )
            InstallLaunchResult.Launched
        } catch (_: ActivityNotFoundException) {
            InstallLaunchResult.NoInstaller
        }
    }

    private fun downloadAndVerifyInternal(
        appContext: Context,
        store: UpdateStore,
        manifest: UpdateManifest,
        auto: Boolean
    ) {
        val mode = store.getMode()
        if (!UpdatePolicy.isAllowedHttpsUrl(manifest.apkUrl)) {
            publish(
                currentState(appContext).copy(
                    mode = mode,
                    phase = UpdatePhase.ERROR,
                    remoteManifest = manifest,
                    errorMessage = appContext.getString(R.string.update_err_verify)
                )
            )
            return
        }

        val dir = File(appContext.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
        val partFile = File(dir, "FastCash-${manifest.versionCode}.apk.part")
        val finalFile = apkFileFor(appContext, manifest.versionCode)
        partFile.delete()

        publish(
            UpdateState(
                mode = mode,
                phase = UpdatePhase.DOWNLOADING,
                lastCheckedAtMs = store.getLastCheckedAtMs(),
                lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                remoteManifest = manifest,
                downloadProgressPct = 0
            )
        )

        var connection: HttpURLConnection? = null
        try {
            connection = openAllowedHttpsConnection(manifest.apkUrl)
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }

            val totalBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                connection.contentLengthLong.takeIf { it > 0L } ?: manifest.sizeBytes
            } else {
                connection.contentLength.toLong().takeIf { it > 0L } ?: manifest.sizeBytes
            }
            if (totalBytes > MAX_APK_BYTES) {
                throw IllegalStateException("APK exceeds safety limit")
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastReportedPct = -1

            connection.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) {
                            throw IllegalStateException("APK exceeded safety limit")
                        }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)

                        if (totalBytes > 0L) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct && (pct - lastReportedPct >= 3 || pct == 100)) {
                                lastReportedPct = pct
                                publish(
                                    currentState.copy(
                                        phase = UpdatePhase.DOWNLOADING,
                                        downloadProgressPct = pct
                                    )
                                )
                            }
                        }
                    }
                    output.flush()
                }
            }

            val computedSha256 = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            if (!UpdatePolicy.isExpectedSha256(computedSha256, manifest.sha256)) {
                partFile.delete()
                publish(
                    currentState.copy(
                        phase = UpdatePhase.ERROR,
                        downloadProgressPct = 0,
                        errorMessage = appContext.getString(R.string.update_err_verify)
                    )
                )
                return
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            if (!verifyArchiveMatchesInstalledApp(appContext, finalFile, manifest.versionCode)) {
                finalFile.delete()
                publish(
                    currentState.copy(
                        phase = UpdatePhase.ERROR,
                        downloadProgressPct = 0,
                        errorMessage = appContext.getString(R.string.update_err_signature)
                    )
                )
                return
            }

            cleanupUpdatesDir(appContext, keepVersionCode = manifest.versionCode)
            store.setDownloadedVersionCode(manifest.versionCode)

            publish(
                UpdateState(
                    mode = mode,
                    phase = UpdatePhase.READY_TO_INSTALL,
                    lastCheckedAtMs = store.getLastCheckedAtMs(),
                    lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                    remoteManifest = manifest,
                    downloadedVersionCode = manifest.versionCode,
                    downloadProgressPct = 100
                )
            )
            PostHogClient.track(
                appContext,
                "update_downloaded",
                mapOf(
                    "target_version_code" to manifest.versionCode,
                    "target_version_name" to manifest.versionName,
                    "auto" to auto
                )
            )
            if (!tryBackgroundSilentInstall(appContext, store, manifest, mode)) {
                maybeNotifyReady(appContext, store, manifest)
            }
        } catch (_: Exception) {
            partFile.delete()
            publish(
                UpdateState(
                    mode = mode,
                    phase = UpdatePhase.ERROR,
                    lastCheckedAtMs = store.getLastCheckedAtMs(),
                    lastNotifiedVersionCode = store.getLastNotifiedVersionCode(),
                    remoteManifest = manifest,
                    errorMessage = appContext.getString(R.string.update_err_network)
                )
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun maybeNotifyAvailable(context: Context, store: UpdateStore, manifest: UpdateManifest) {
        if (!UpdatePolicy.shouldNotify(store.getLastNotifiedVersionCode(), manifest.versionCode)) return
        if (UpdateNotifier.canPostNotifications(context)) {
            UpdateNotifier.notifyUpdateAvailable(context, manifest)
            store.setLastNotifiedVersionCode(manifest.versionCode)
        }
    }

    private fun maybeNotifyReady(context: Context, store: UpdateStore, manifest: UpdateManifest) {
        if (!UpdatePolicy.shouldNotify(store.getLastNotifiedVersionCode(), manifest.versionCode)) return
        if (UpdateNotifier.canPostNotifications(context)) {
            UpdateNotifier.notifyUpdateReady(context, manifest)
            store.setLastNotifiedVersionCode(manifest.versionCode)
        }
    }

    private fun fetchTextHttps(url: String): String {
        val connection = openAllowedHttpsConnection(url)
        return try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_MANIFEST_BYTES) {
                        throw IllegalStateException("Manifest too large")
                    }
                    out.write(buffer, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun openAllowedHttpsConnection(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            if (!UpdatePolicy.isAllowedHttpsUrl(currentUrl)) {
                throw SecurityException("Disallowed update URL host")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val location = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (location.isBlank()) throw IllegalStateException("Empty redirect")
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun verifyApkIntegrity(context: Context, file: File, manifest: UpdateManifest): Boolean {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            UpdatePolicy.isExpectedSha256(hex, manifest.sha256) &&
                verifyArchiveMatchesInstalledApp(context, file, manifest.versionCode)
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyArchiveMatchesInstalledApp(
        context: Context,
        apkFile: File,
        expectedVersionCode: Int
    ): Boolean {
        val pm = context.packageManager
        // On Android 9-10 (API 28-29), PackageManager.getPackageArchiveInfo only collects
        // certificates when GET_SIGNATURES is set alongside GET_SIGNING_CERTIFICATES.
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            PackageManager.GET_SIGNATURES
        }

        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
        if (archiveInfo.packageName != context.packageName) return false

        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode.toInt()
        } else {
            archiveInfo.versionCode
        }
        if (archiveVersionCode != expectedVersionCode) return false

        val installedInfo = pm.getPackageInfo(context.packageName, flags) ?: return false
        val installedCerts = extractCertSha256Set(installedInfo)
        val archiveCerts = extractCertSha256Set(archiveInfo)
        return installedCerts.isNotEmpty() && archiveCerts.any { it in installedCerts }
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256Set(info: android.content.pm.PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            when {
                signingInfo != null && signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                signingInfo != null -> signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners
                else -> info.signatures
            }
        } else {
            info.signatures
        } ?: return emptySet()

        val result = HashSet<String>(signatures.size)
        for (sig in signatures) {
            val hash = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            result.add(hash.joinToString("") { "%02x".format(Locale.ROOT, it) })
        }
        return result
    }

    private fun apkFileFor(context: Context, versionCode: Int): File {
        return File(File(context.cacheDir, UPDATES_SUBDIR), "FastCash-$versionCode.apk")
    }

    private fun cleanupUpdatesDir(context: Context, keepVersionCode: Int?) {
        val dir = File(context.cacheDir, UPDATES_SUBDIR)
        if (!dir.exists()) return
        val keepName = keepVersionCode?.let { "FastCash-$it.apk" }
        dir.listFiles()?.forEach { file ->
            if (keepName == null || file.name != keepName) {
                file.delete()
            }
        }
    }

    private fun publish(state: UpdateState) {
        currentState = state
        mainHandler.post {
            for (listener in listeners) {
                listener(state)
            }
        }
    }
}
