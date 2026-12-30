package com.cashquick.ussd.domain

data class AnalyticsEvent(
    val event: String,
    val timestampIso: String,
    val properties: Map<String, Any>
)

data class DeviceContext(
    val appVersion: String,
    val appVersionCode: Int,
    val androidSdk: Int,
    val manufacturer: String,
    val model: String,
    val updateMode: String
)
