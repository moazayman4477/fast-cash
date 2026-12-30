package com.cashquick.ussd.domain

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object AnalyticsPayloadBuilder {

    const val MAX_QUEUE_SIZE = 100
    const val MAX_BATCH_SIZE = 50
    private const val MAX_STRING_LENGTH = 120

    val ALLOWED_EVENTS: Set<String> = setOf(
        "app_first_open",
        "app_updated",
        "app_opened",
        "transfer_initiated",
        "balance_checked",
        "ussd_copied",
        "favorite_saved",
        "favorite_removed",
        "developer_link_clicked",
        "update_mode_changed",
        "update_check_result",
        "update_downloaded",
        "update_install_prompted"
    )

    val ALLOWED_PROPERTY_KEYS: Set<String> = setOf(
        "is_first_install",
        "from_version_code",
        "to_version_code",
        "source",
        "favorites_count",
        "carrier",
        "channel",
        "mode",
        "status",
        "remote_version_code",
        "target_version_code",
        "target_version_name",
        "auto"
    )

    fun sanitizeEvent(
        event: String,
        rawProps: Map<String, Any?>,
        context: DeviceContext,
        timestampIso: String
    ): AnalyticsEvent? {
        if (event !in ALLOWED_EVENTS) return null

        val safeProps = LinkedHashMap<String, Any>()
        safeProps["platform"] = "android"
        safeProps["app_version"] = context.appVersion.take(MAX_STRING_LENGTH)
        safeProps["app_version_code"] = context.appVersionCode
        safeProps["android_sdk"] = context.androidSdk
        safeProps["device_manufacturer"] = context.manufacturer.trim().take(MAX_STRING_LENGTH)
        safeProps["device_model"] = context.model.trim().take(MAX_STRING_LENGTH)
        safeProps["update_mode"] = context.updateMode.trim().take(MAX_STRING_LENGTH)

        for ((key, value) in rawProps) {
            if (key !in ALLOWED_PROPERTY_KEYS || value == null) continue
            when (value) {
                is Boolean, is Int, is Long -> safeProps[key] = value
                is String -> safeProps[key] = value.trim().take(MAX_STRING_LENGTH)
            }
        }

        return AnalyticsEvent(
            event = event,
            timestampIso = timestampIso,
            properties = safeProps
        )
    }

    fun enqueue(
        queue: List<AnalyticsEvent>,
        item: AnalyticsEvent,
        maxSize: Int = MAX_QUEUE_SIZE
    ): List<AnalyticsEvent> {
        if (maxSize <= 0) return emptyList()
        val combined = queue + item
        return if (combined.size <= maxSize) {
            combined
        } else {
            combined.takeLast(maxSize)
        }
    }

    fun buildBatchPayloadJson(
        apiKey: String,
        distinctId: String,
        events: List<AnalyticsEvent>
    ): String? {
        val cleanKey = apiKey.trim()
        val cleanDistinctId = distinctId.trim()
        if (cleanKey.isEmpty() || cleanDistinctId.isEmpty() || events.isEmpty()) return null

        val batch = JSONArray()
        for (item in events) {
            val propsObj = JSONObject()
            propsObj.put("distinct_id", cleanDistinctId)
            for ((key, value) in item.properties) {
                if (key == "\$geoip_disable") continue
                propsObj.put(key, value)
            }

            val eventObj = JSONObject()
            eventObj.put("event", item.event)
            eventObj.put("distinct_id", cleanDistinctId)
            eventObj.put("timestamp", item.timestampIso)
            eventObj.put("properties", propsObj)
            batch.put(eventObj)
        }

        return JSONObject()
            .put("api_key", cleanKey)
            .put("batch", batch)
            .toString()
    }

    fun queueToJson(events: List<AnalyticsEvent>): String {
        val array = JSONArray()
        for (item in events) {
            val propsObj = JSONObject()
            for ((key, value) in item.properties) {
                propsObj.put(key, value)
            }
            array.put(
                JSONObject()
                    .put("event", item.event)
                    .put("timestamp", item.timestampIso)
                    .put("properties", propsObj)
            )
        }
        return array.toString()
    }

    fun queueFromJson(raw: String?): List<AnalyticsEvent> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val result = ArrayList<AnalyticsEvent>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val event = obj.optString("event", "")
                val timestamp = obj.optString("timestamp", "")
                if (event !in ALLOWED_EVENTS || timestamp.isEmpty()) continue
                val propsObj = obj.optJSONObject("properties")
                val props = LinkedHashMap<String, Any>()
                if (propsObj != null) {
                    val keys = propsObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val value = propsObj.opt(key)
                        if (value != null && value !== JSONObject.NULL &&
                            (value is String || value is Boolean || value is Int || value is Long)
                        ) {
                            props[key] = value
                        }
                    }
                }
                result.add(AnalyticsEvent(event = event, timestampIso = timestamp, properties = props))
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun formatIsoUtc(epochMs: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.format(Date(epochMs))
    }
}
