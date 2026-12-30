package com.cashquick.ussd.data

import android.content.Context
import com.cashquick.ussd.domain.AnalyticsEvent
import com.cashquick.ussd.domain.AnalyticsPayloadBuilder
import java.util.UUID

class AnalyticsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getOrCreateDistinctId(): String {
        val existing = prefs.getString(KEY_DISTINCT_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DISTINCT_ID, created).apply()
        return created
    }

    @Synchronized
    fun isFirstOpenSent(): Boolean = prefs.getBoolean(KEY_FIRST_OPEN_SENT, false)

    @Synchronized
    fun markFirstOpenSent() {
        prefs.edit().putBoolean(KEY_FIRST_OPEN_SENT, true).apply()
    }

    @Synchronized
    fun getLastSeenVersionCode(): Int = prefs.getInt(KEY_LAST_SEEN_VERSION_CODE, 0)

    @Synchronized
    fun setLastSeenVersionCode(versionCode: Int) {
        prefs.edit().putInt(KEY_LAST_SEEN_VERSION_CODE, versionCode).apply()
    }

    @Synchronized
    fun getLastSessionEventMs(): Long = prefs.getLong(KEY_LAST_SESSION_EVENT_MS, 0L)

    @Synchronized
    fun setLastSessionEventMs(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_SESSION_EVENT_MS, epochMs).apply()
    }

    @Synchronized
    fun loadQueue(): List<AnalyticsEvent> {
        return AnalyticsPayloadBuilder.queueFromJson(prefs.getString(KEY_QUEUE, null))
    }

    @Synchronized
    fun saveQueue(events: List<AnalyticsEvent>) {
        prefs.edit().putString(KEY_QUEUE, AnalyticsPayloadBuilder.queueToJson(events)).apply()
    }

    @Synchronized
    fun enqueue(event: AnalyticsEvent) {
        val next = AnalyticsPayloadBuilder.enqueue(loadQueue(), event)
        saveQueue(next)
    }

    @Synchronized
    fun removeLeading(count: Int) {
        if (count <= 0) return
        val current = loadQueue()
        val remaining = if (count >= current.size) emptyList() else current.drop(count)
        saveQueue(remaining)
    }

    companion object {
        private const val PREFS_NAME = "cash_quick_analytics"
        private const val KEY_DISTINCT_ID = "distinct_id"
        private const val KEY_FIRST_OPEN_SENT = "first_open_sent"
        private const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"
        private const val KEY_LAST_SESSION_EVENT_MS = "last_session_event_ms"
        private const val KEY_QUEUE = "event_queue_v1"
    }
}
