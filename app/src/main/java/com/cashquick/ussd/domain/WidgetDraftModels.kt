package com.cashquick.ussd.domain

enum class WidgetField {
    PHONE,
    AMOUNT
}

data class WidgetDraftState(
    val phoneDigits: String = "",
    val phoneLabel: String = "",
    val amountDigits: String = "",
    val activeField: WidgetField = WidgetField.PHONE
)
