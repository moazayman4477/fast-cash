package com.cashquick.ussd.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsPayloadBuilderTest {

    private val ctx = DeviceContext(
        appVersion = "1.1.0",
        appVersionCode = 2,
        androidSdk = 35,
        manufacturer = "Samsung",
        model = "SM-A556E",
        updateMode = "auto_download"
    )

    @Test
    fun sanitizeEvent_rejectsUnknownEvent() {
        val event = AnalyticsPayloadBuilder.sanitizeEvent(
            event = "raw_transfer_data",
            rawProps = mapOf("source" to "app"),
            context = ctx,
            timestampIso = "2026-12-30T15:00:00Z"
        )
        assertNull(event)
    }

    @Test
    fun sanitizeEvent_stripsSensitiveAndUnknownKeysAndKeepsGeoIpEnabled() {
        val event = AnalyticsPayloadBuilder.sanitizeEvent(
            event = "transfer_initiated",
            rawProps = mapOf(
                "source" to "widget",
                "carrier" to "vodafone",
                "phone" to "01060057516",
                "amount" to "500",
                "label" to "أحمد",
                "\$geoip_disable" to true
            ),
            context = ctx,
            timestampIso = "2026-12-30T15:00:00Z"
        )
        assertNotNull(event)
        val props = event!!.properties
        assertEquals("widget", props["source"])
        assertEquals("vodafone", props["carrier"])
        assertEquals("android", props["platform"])
        assertEquals("1.1.0", props["app_version"])
        assertEquals(2, props["app_version_code"])
        assertEquals(35, props["android_sdk"])
        assertEquals("Samsung", props["device_manufacturer"])
        assertEquals("SM-A556E", props["device_model"])
        assertEquals("auto_download", props["update_mode"])
        assertFalse(props.containsKey("phone"))
        assertFalse(props.containsKey("amount"))
        assertFalse(props.containsKey("label"))
        assertFalse(props.containsKey("\$geoip_disable"))
    }

    @Test
    fun enqueue_boundsQueueFifo() {
        var queue = emptyList<AnalyticsEvent>()
        for (i in 1..105) {
            val item = AnalyticsPayloadBuilder.sanitizeEvent(
                event = "app_opened",
                rawProps = mapOf("favorites_count" to i),
                context = ctx,
                timestampIso = "2026-12-30T15:00:00Z"
            )!!
            queue = AnalyticsPayloadBuilder.enqueue(queue, item, maxSize = 100)
        }
        assertEquals(100, queue.size)
        assertEquals(6, queue.first().properties["favorites_count"])
        assertEquals(105, queue.last().properties["favorites_count"])
    }

    @Test
    fun buildBatchPayloadJson_guardsBlankApiKeyAndSerializesBatch() {
        val event = AnalyticsPayloadBuilder.sanitizeEvent(
            event = "developer_link_clicked",
            rawProps = mapOf("channel" to "whatsapp"),
            context = ctx,
            timestampIso = "2026-12-30T15:00:00Z"
        )!!

        assertNull(AnalyticsPayloadBuilder.buildBatchPayloadJson("  ", "anon-1", listOf(event)))
        assertNull(AnalyticsPayloadBuilder.buildBatchPayloadJson("phc_test", "", listOf(event)))
        assertNull(AnalyticsPayloadBuilder.buildBatchPayloadJson("phc_test", "anon-1", emptyList()))

        val jsonStr = AnalyticsPayloadBuilder.buildBatchPayloadJson("phc_test", "anon-1", listOf(event))
        assertNotNull(jsonStr)
        val root = JSONObject(jsonStr!!)
        assertEquals("phc_test", root.getString("api_key"))
        val batch = root.getJSONArray("batch")
        assertEquals(1, batch.length())
        val first = batch.getJSONObject(0)
        assertEquals("developer_link_clicked", first.getString("event"))
        assertEquals("anon-1", first.getString("distinct_id"))
        assertEquals("2026-12-30T15:00:00Z", first.getString("timestamp"))
        val props = first.getJSONObject("properties")
        assertEquals("whatsapp", props.getString("channel"))
        assertFalse(props.has("\$geoip_disable"))
    }

    @Test
    fun queueJsonRoundTrip_andMalformedRecovery() {
        val event = AnalyticsPayloadBuilder.sanitizeEvent(
            event = "balance_checked",
            rawProps = mapOf("source" to "app"),
            context = ctx,
            timestampIso = "2026-12-30T15:00:00Z"
        )!!
        val encoded = AnalyticsPayloadBuilder.queueToJson(listOf(event))
        val decoded = AnalyticsPayloadBuilder.queueFromJson(encoded)
        assertEquals(1, decoded.size)
        assertEquals("balance_checked", decoded[0].event)
        assertEquals("app", decoded[0].properties["source"])
        assertEquals("1.1.0", decoded[0].properties["app_version"])

        assertTrue(AnalyticsPayloadBuilder.queueFromJson("{broken-json").isEmpty())
        assertTrue(AnalyticsPayloadBuilder.queueFromJson(null).isEmpty())
    }

    @Test
    fun formatIsoUtc_producesExpectedFormat() {
        assertEquals("2026-12-30T00:00:00Z", AnalyticsPayloadBuilder.formatIsoUtc(1798588800000L))
    }
}
