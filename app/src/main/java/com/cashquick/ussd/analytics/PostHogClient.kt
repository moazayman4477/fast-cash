package com.cashquick.ussd.analytics

import android.content.Context
import android.os.Build
import com.cashquick.ussd.BuildConfig
import com.cashquick.ussd.data.AnalyticsStore
import com.cashquick.ussd.data.UpdateStore
import com.cashquick.ussd.domain.AnalyticsPayloadBuilder
import com.cashquick.ussd.domain.DeviceContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object PostHogClient {

    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 5_000
    private const val SESSION_GAP_MS = 5L * 60L * 1000L

    private val flushing = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FastCash-Analytics").apply { isDaemon = true }
    }

    private fun isConfigured(): Boolean {
        return BuildConfig.POSTHOG_API_KEY.isNotBlank() && BuildConfig.POSTHOG_HOST.isNotBlank()
    }

    private fun buildDeviceContext(context: Context): DeviceContext {
        return DeviceContext(
            appVersion = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidSdk = Build.VERSION.SDK_INT,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            updateMode = UpdateStore(context).getMode().analyticsValue
        )
    }

    fun track(
        context: Context,
        event: String,
        properties: Map<String, Any?> = emptyMap(),
        flushNow: Boolean = true
    ) {
        if (!isConfigured()) return
        val appContext = context.applicationContext
        val sanitized = AnalyticsPayloadBuilder.sanitizeEvent(
            event = event,
            rawProps = properties,
            context = buildDeviceContext(appContext),
            timestampIso = AnalyticsPayloadBuilder.formatIsoUtc(System.currentTimeMillis())
        ) ?: return

        AnalyticsStore(appContext).enqueue(sanitized)
        if (flushNow) {
            flushAsync(appContext)
        }
    }

    fun trackSessionLifecycle(context: Context, source: String, favoritesCount: Int) {
        if (!isConfigured()) return
        val appContext = context.applicationContext
        val store = AnalyticsStore(appContext)
        val nowMs = System.currentTimeMillis()
        var enqueuedAny = false

        if (!store.isFirstOpenSent()) {
            store.markFirstOpenSent()
            track(
                context = appContext,
                event = "app_first_open",
                properties = mapOf("is_first_install" to true),
                flushNow = false
            )
            enqueuedAny = true
        }

        val lastSeenVersion = store.getLastSeenVersionCode()
        if (lastSeenVersion > 0 && BuildConfig.VERSION_CODE > lastSeenVersion) {
            track(
                context = appContext,
                event = "app_updated",
                properties = mapOf(
                    "from_version_code" to lastSeenVersion,
                    "to_version_code" to BuildConfig.VERSION_CODE
                ),
                flushNow = false
            )
            enqueuedAny = true
        }
        if (lastSeenVersion != BuildConfig.VERSION_CODE) {
            store.setLastSeenVersionCode(BuildConfig.VERSION_CODE)
        }

        val lastSessionMs = store.getLastSessionEventMs()
        if (lastSessionMs == 0L || nowMs < lastSessionMs || (nowMs - lastSessionMs) >= SESSION_GAP_MS) {
            store.setLastSessionEventMs(nowMs)
            track(
                context = appContext,
                event = "app_opened",
                properties = mapOf(
                    "source" to source,
                    "favorites_count" to favoritesCount
                ),
                flushNow = false
            )
            enqueuedAny = true
        }

        if (enqueuedAny) {
            flushAsync(appContext)
        }
    }

    fun flushAsync(context: Context) {
        if (!isConfigured()) return
        val appContext = context.applicationContext
        executor.execute { flushBlocking(appContext) }
    }

    fun flushBlocking(context: Context) {
        if (!isConfigured()) return
        if (!flushing.compareAndSet(false, true)) return
        try {
            val appContext = context.applicationContext
            val store = AnalyticsStore(appContext)
            val distinctId = store.getOrCreateDistinctId()
            val endpoint = BuildConfig.POSTHOG_HOST.trimEnd('/') + "/batch/"
            if (!endpoint.startsWith("https://")) return

            repeat(2) {
                val batch = store.loadQueue().take(AnalyticsPayloadBuilder.MAX_BATCH_SIZE)
                if (batch.isEmpty()) return
                val payload = AnalyticsPayloadBuilder.buildBatchPayloadJson(
                    apiKey = BuildConfig.POSTHOG_API_KEY,
                    distinctId = distinctId,
                    events = batch
                ) ?: return

                val statusCode = postJson(endpoint, payload)
                when {
                    statusCode in 200..299 -> store.removeLeading(batch.size)
                    statusCode in 400..499 -> {
                        store.removeLeading(batch.size)
                        return
                    }
                    else -> return
                }
            }
        } catch (_: Exception) {
            // Keep events queued for next flush attempt.
        } finally {
            flushing.set(false)
        }
    }

    private fun postJson(endpoint: String, jsonBody: String): Int {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            connection.responseCode
        } catch (_: Exception) {
            -1
        } finally {
            connection?.disconnect()
        }
    }
}
